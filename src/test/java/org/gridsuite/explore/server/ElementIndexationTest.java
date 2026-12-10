/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.explore.server.dto.elasticsearch.DirectoryElementInfos;
import org.gridsuite.explore.server.dto.indexation.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.indexation.ElementsIndexationUpdate;
import org.gridsuite.explore.server.elasticsearch.DirectoryElementInfosRepository;
import org.gridsuite.explore.server.services.DirectoryElementInfosService;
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
import org.springframework.web.client.ResourceAccessException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * Indexation of the directory elements from the messages published by the directory-server.
 *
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
    private DirectoryElementInfosRepository directoryElementInfosRepository;

    @Autowired
    private DirectoryElementInfosService directoryElementInfosService;

    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;

    @BeforeEach
    void setUp() {
        directoryElementInfosRepository.deleteAll();
    }

    @Test
    void testIndexAndDeleteElements() throws Exception {
        UUID modificationUuid = UUID.randomUUID();
        UUID studyUuid = UUID.randomUUID();
        UUID unknownTypeUuid = UUID.randomUUID();
        when(networkModificationRestService.getMetadata(List.of(modificationUuid)))
            .thenReturn(List.of(Map.of("id", modificationUuid.toString(), NetworkModificationRestService.NAME, "my modification")));

        sendIndexation(new ElementsIndexationUpdate(List.of(
            elementInfos(DIRECTORY_UUID, "directory", "DIRECTORY", List.of(ROOT_DIRECTORY_UUID), List.of("root")),
            // the name of a modification is not stored in the directory-server
            elementInfos(modificationUuid, null, "MODIFICATION", PATH_UUID, PATH_NAME),
            elementInfos(studyUuid, "study", "STUDY", PATH_UUID, PATH_NAME),
            elementInfos(unknownTypeUuid, "element", "UNKNOWN_TYPE", PATH_UUID, PATH_NAME)
        ), List.of()));

        assertEquals("directory", getIndexedElement(DIRECTORY_UUID).getName());
        assertEquals(List.of("root"), getIndexedElement(DIRECTORY_UUID).getPathName());
        assertEquals("study", getIndexedElement(studyUuid).getName());
        assertEquals("element", getIndexedElement(unknownTypeUuid).getName());

        // the name of the modification is overridden by the network-modification-server one
        DirectoryElementInfos indexedModification = getIndexedElement(modificationUuid);
        assertEquals(DirectoryElementInfos.builder()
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
        assertEquals(List.of(modificationUuid), directoryElementInfosService.searchElements("modif", "", PageRequest.of(0, 10))
            .map(DirectoryElementInfos::getId).toList());

        sendIndexation(new ElementsIndexationUpdate(List.of(), List.of(modificationUuid, studyUuid)));
        assertTrue(directoryElementInfosRepository.findById(modificationUuid).isEmpty());
        assertTrue(directoryElementInfosRepository.findById(studyUuid).isEmpty());
        assertEquals(2, directoryElementInfosRepository.count());
    }

    @Test
    void testElementsIndexedWithDirectoryDataWhenOverrideFails() throws Exception {
        UUID modificationUuid = UUID.randomUUID();
        UUID studyUuid = UUID.randomUUID();
        when(networkModificationRestService.getMetadata(anyList())).thenThrow(new ResourceAccessException("network-modification-server unavailable"));

        sendIndexation(new ElementsIndexationUpdate(List.of(
            elementInfos(modificationUuid, null, "MODIFICATION", PATH_UUID, PATH_NAME),
            elementInfos(studyUuid, "study", "STUDY", PATH_UUID, PATH_NAME)
        ), List.of()));

        // the move of a modification must be indexed even if its name can't be retrieved
        DirectoryElementInfos indexedModification = getIndexedElement(modificationUuid);
        assertNull(indexedModification.getName());
        assertEquals(PATH_NAME, indexedModification.getPathName());
        assertEquals("study", getIndexedElement(studyUuid).getName());
    }

    @Test
    void testOverridesArePartitioned() throws Exception {
        List<UUID> modificationsUuids = IntStream.range(0, 150).mapToObj(i -> UUID.randomUUID()).toList();
        when(networkModificationRestService.getMetadata(anyList())).thenAnswer(invocation -> {
            List<UUID> uuids = invocation.getArgument(0);
            return uuids.stream()
                .map(uuid -> Map.<String, Object>of("id", uuid.toString(), NetworkModificationRestService.NAME, "name-" + uuid))
                .toList();
        });

        sendIndexation(new ElementsIndexationUpdate(
            modificationsUuids.stream().map(uuid -> elementInfos(uuid, null, "MODIFICATION", PATH_UUID, PATH_NAME)).toList(),
            List.of()));

        verify(networkModificationRestService, times(1)).getMetadata(modificationsUuids.subList(0, 100));
        verify(networkModificationRestService, times(1)).getMetadata(modificationsUuids.subList(100, 150));
        assertEquals(150, directoryElementInfosRepository.count());
        modificationsUuids.forEach(uuid -> assertEquals("name-" + uuid, getIndexedElement(uuid).getName()));
    }

    private void sendIndexation(ElementsIndexationUpdate elementsIndexationUpdate) throws Exception {
        input.send(MessageBuilder.withPayload(objectMapper.writeValueAsString(elementsIndexationUpdate)).build(), ELEMENTS_INDEXATION_DESTINATION);
    }

    private DirectoryElementInfos getIndexedElement(UUID uuid) {
        return directoryElementInfosRepository.findById(uuid).orElseThrow(() -> new AssertionError("element " + uuid + " should be indexed"));
    }

    private static ElementIndexationInfos elementInfos(UUID uuid, String name, String type, List<UUID> pathUuid, List<String> pathName) {
        return new ElementIndexationInfos(uuid, name, pathUuid.getLast(), type, "owner", MODIFICATION_DATE, pathUuid, pathName);
    }
}
