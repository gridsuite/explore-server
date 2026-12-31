/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import org.gridsuite.explore.server.dto.elasticsearch.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.elasticsearch.IndexationAction;
import org.gridsuite.explore.server.elasticsearch.ElementIndexationRepository;
import org.gridsuite.explore.server.services.elasticsearch.ElementSearchService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.stream.binder.test.InputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.data.domain.PageRequest;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.gridsuite.explore.server.services.ConsumerService.HEADER_INDEXATION_ACTION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/**
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@SpringBootTest(classes = {ExploreApplication.class, TestChannelBinderConfiguration.class})
class ElementIndexationTest {
    private static final String ELEMENTS_INDEXATION_DESTINATION = "directory.elements.indexation";

    private static final UUID ROOT_DIRECTORY_UUID = UUID.randomUUID();
    private static final UUID DIRECTORY_UUID = UUID.randomUUID();
    private static final List<UUID> PATH_UUID = List.of(ROOT_DIRECTORY_UUID, DIRECTORY_UUID);
    private static final List<String> PATH_NAME = List.of("root", "directory");
    private static final Instant MODIFICATION_DATE = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private InputDestination input;

    @Autowired
    private ElementIndexationRepository elementIndexationRepository;

    @Autowired
    private ElementSearchService elementSearchService;

    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;

    @BeforeEach
    void setUp() {
        elementIndexationRepository.deleteAll();
    }

    @Test
    void testIndexAndDeleteElements() throws Exception {
        UUID modificationUuid = UUID.randomUUID();
        UUID studyUuid = UUID.randomUUID();
        when(networkModificationRestService.getMetadata(List.of(modificationUuid)))
                .thenReturn(List.of(Map.of("id", modificationUuid.toString(), NetworkModificationRestService.NAME, "my modification")));

        sendIndexation(
                List.of(
                        createIndexationInfos(DIRECTORY_UUID, "directory", "DIRECTORY", List.of(ROOT_DIRECTORY_UUID), List.of("root")),
                        // the name of a modification is not stored in the directory-server
                        createIndexationInfos(modificationUuid, null, "MODIFICATION", PATH_UUID, PATH_NAME),
                        createIndexationInfos(studyUuid, "study", "STUDY", PATH_UUID, PATH_NAME)
                ),
                IndexationAction.ADD
        );

        assertEquals("directory", getIndexedElement(DIRECTORY_UUID).getName());
        assertEquals(List.of("root"), getIndexedElement(DIRECTORY_UUID).getPathName());
        assertEquals("study", getIndexedElement(studyUuid).getName());

        // the name of the modification is overridden by the network-modification-server one
        ElementIndexationInfos indexedModification = getIndexedElement(modificationUuid);
        assertEquals(ElementIndexationInfos.builder()
                        .id(modificationUuid)
                        .name("my modification")
                        .parentId(DIRECTORY_UUID)
                        .type("MODIFICATION")
                        .owner("owner")
                        .lastModificationDate(MODIFICATION_DATE)
                        .pathUuid(PATH_UUID)
                        .pathName(PATH_NAME)
                        .build(),
                indexedModification);
        verify(networkModificationRestService, times(1)).getMetadata(List.of(modificationUuid));

        // so it can be found by its name
        assertEquals(List.of(modificationUuid), elementSearchService.searchElements("modif", "", PageRequest.of(0, 10))
                .map(ElementIndexationInfos::getId).toList());

        sendIndexation(
                List.of(ElementIndexationInfos.builder().id(modificationUuid).build(), ElementIndexationInfos.builder().id(studyUuid).build()),
                IndexationAction.DELETE
        );
        assertTrue(elementIndexationRepository.findById(modificationUuid).isEmpty());
        assertTrue(elementIndexationRepository.findById(studyUuid).isEmpty());
        assertEquals(1, elementIndexationRepository.count());
    }

    private void sendIndexation(List<ElementIndexationInfos> indexationInfos, IndexationAction action) {
        input.send(
                MessageBuilder.withPayload(indexationInfos).setHeader(HEADER_INDEXATION_ACTION, action.name()).build(),
                ELEMENTS_INDEXATION_DESTINATION
        );
    }

    private ElementIndexationInfos getIndexedElement(UUID uuid) {
        return elementIndexationRepository.findById(uuid).orElseThrow(() -> new AssertionError("element " + uuid + " should be indexed"));
    }

    private static ElementIndexationInfos createIndexationInfos(UUID uuid, String name, String type, List<UUID> pathUuid, List<String> pathName) {
        return new ElementIndexationInfos(uuid, name, pathUuid.getLast(), type, "owner", 0, MODIFICATION_DATE, pathName, pathUuid);
    }
}
