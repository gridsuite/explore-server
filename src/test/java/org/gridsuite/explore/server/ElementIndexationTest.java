/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.explore.server.dto.elasticsearch.IndexedElementsInfos;
import org.gridsuite.explore.server.dto.indexation.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.indexation.ElementsIndexationUpdate;
import org.gridsuite.explore.server.elasticsearch.ElasticsearchElementsRepository;
import org.gridsuite.explore.server.services.ElementSearchService;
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
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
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
    private ObjectMapper objectMapper;

    @Autowired
    private ElasticsearchElementsRepository elasticsearchElementsRepository;

    @Autowired
    private ElementSearchService elementSearchService;

    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;

    @BeforeEach
    void setUp() {
        elasticsearchElementsRepository.deleteAll();
    }

    @Test
    void testIndexAndDeleteElements() throws Exception {
        UUID modificationUuid = UUID.randomUUID();
        UUID studyUuid = UUID.randomUUID();
        when(networkModificationRestService.getMetadata(List.of(modificationUuid)))
            .thenReturn(List.of(Map.of("id", modificationUuid.toString(), NetworkModificationRestService.NAME, "my modification")));

        sendIndexation(new ElementsIndexationUpdate(List.of(
            elementInfos(DIRECTORY_UUID, "directory", "DIRECTORY", List.of(ROOT_DIRECTORY_UUID), List.of("root")),
            // the name of a modification is not stored in the directory-server
            elementInfos(modificationUuid, null, "MODIFICATION", PATH_UUID, PATH_NAME),
            elementInfos(studyUuid, "study", "STUDY", PATH_UUID, PATH_NAME)
        ), List.of()));

        assertEquals("directory", getIndexedElement(DIRECTORY_UUID).getName());
        assertEquals(List.of("root"), getIndexedElement(DIRECTORY_UUID).getPathName());
        assertEquals("study", getIndexedElement(studyUuid).getName());

        // the name of the modification is overridden by the network-modification-server one
        IndexedElementsInfos indexedModification = getIndexedElement(modificationUuid);
        assertEquals(IndexedElementsInfos.builder()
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
            .map(IndexedElementsInfos::getId).toList());

        sendIndexation(new ElementsIndexationUpdate(List.of(), List.of(modificationUuid, studyUuid)));
        assertTrue(elasticsearchElementsRepository.findById(modificationUuid).isEmpty());
        assertTrue(elasticsearchElementsRepository.findById(studyUuid).isEmpty());
        assertEquals(1, elasticsearchElementsRepository.count());
    }

    private void sendIndexation(ElementsIndexationUpdate elementsIndexationUpdate) throws Exception {
        input.send(MessageBuilder.withPayload(objectMapper.writeValueAsString(elementsIndexationUpdate)).build(), ELEMENTS_INDEXATION_DESTINATION);
    }

    private IndexedElementsInfos getIndexedElement(UUID uuid) {
        return elasticsearchElementsRepository.findById(uuid).orElseThrow(() -> new AssertionError("element " + uuid + " should be indexed"));
    }

    private static ElementIndexationInfos elementInfos(UUID uuid, String name, String type, List<UUID> pathUuid, List<String> pathName) {
        return new ElementIndexationInfos(uuid, name, pathUuid.getLast(), type, "owner", MODIFICATION_DATE, pathUuid, pathName);
    }
}
