/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server;

import org.gridsuite.explore.server.services.ExploreService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.gridsuite.explore.server.services.filter.FilterService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.services.modification.NetworkModificationService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/**
 * @author Etienne Lesot <etienne.lesot at rte-france.com>
 */
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "userId")
class ExploreServiceExceptionTest {

    @MockitoBean
    private DirectoryRestService directoryRestService;

    @MockitoSpyBean
    private FilterService filterService;

    @MockitoBean
    private FilterRestService filterRestService;

    @Autowired
    private ExploreService exploreService;

    @MockitoSpyBean
    private NetworkModificationService networkModificationService;

    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;

    @Test
    void testDirectoryServerCrashesWithFilter() {
        // creation
        String creatingErrorMessage = "error when creating element from directory server";
        when(directoryRestService.createElement(any(), any())).thenThrow(new RuntimeException(creatingErrorMessage));
        doNothing().when(filterRestService).insertFilter(any(), any());
        doNothing().when(filterService).delete(any());
        UUID parentDirectoryUuid = UUID.randomUUID();
        String message = assertThrows(RuntimeException.class, () -> exploreService.createFilter("filterId",
                "filterName", "description", parentDirectoryUuid))
                .getMessage();
        ArgumentCaptor<UUID> createdFilterId = ArgumentCaptor.forClass(UUID.class);
        verify(filterRestService, times(1)).insertFilter(any(), createdFilterId.capture());
        verify(filterService, times(1)).delete(createdFilterId.getValue());
        assertEquals(creatingErrorMessage, message);
        reset(filterService);

        // duplication
        String duplicateErrorMessage = "error when duplicating element from directory server";
        when(directoryRestService.duplicateElement(any(), any(), any(), any())).thenThrow(new RuntimeException(duplicateErrorMessage));
        UUID duplicatedFilterId = UUID.randomUUID();
        when(filterRestService.duplicateFilter(any())).thenReturn(duplicatedFilterId);

        UUID sourceFilterId = UUID.randomUUID();
        UUID targetDirectoryId = UUID.randomUUID();
        message = assertThrows(RuntimeException.class, () -> exploreService.duplicateFilter(sourceFilterId, targetDirectoryId))
                .getMessage();
        verify(filterRestService, times(1)).duplicateFilter(any());
        verify(filterService, times(1)).delete(duplicatedFilterId);
        assertEquals(duplicateErrorMessage, message);
    }

    @Test
    void testDirectoryServerCrashesWithNetworkModification() {
        String creatingErrorMessage = "error when creating element from directory server";
        when(directoryRestService.getNameCandidate(any(), any(), any())).thenReturn("name");
        when(directoryRestService.createElement(any(), any())).thenThrow(new RuntimeException(creatingErrorMessage));
        // when(directoryRestService.createElementWithNewName(any(), any(), anyBoolean())).thenThrow(new RuntimeException(creatingErrorMessage));
        UUID createdCompositeModificationId = UUID.randomUUID();
        when(networkModificationRestService.createCompositeModification(anyList(), any(), anyList())).thenReturn(createdCompositeModificationId);

        List<UUID> modificationUuids = List.of(UUID.randomUUID());
        UUID parentDirectoryUuid = UUID.randomUUID();
        String message = assertThrows(RuntimeException.class, () -> exploreService.createCompositeModification(modificationUuids, "name", "description", parentDirectoryUuid, List.of()))
                .getMessage();
        verify(networkModificationRestService, times(1)).createCompositeModification(any(), any(), any());
        verify(networkModificationService, times(1)).delete(createdCompositeModificationId);
        assertEquals(creatingErrorMessage, message);
    }

    @Test
    void testDirectoryServerCrashesAndDeleteElementToo() {
        // creation
        String creatingErrorMessage = "error when creating element from directory server";
        String deletingErrorMessage = "error when deleting filter element";
        when(directoryRestService.createElement(any(), any())).thenThrow(new RuntimeException(creatingErrorMessage));
        doNothing().when(filterRestService).insertFilter(any(), any());
        doThrow(new RuntimeException(deletingErrorMessage)).when(filterService).delete(any());
        UUID parentDirectoryUuid = UUID.randomUUID();
        Throwable throwable = assertThrows(RuntimeException.class, () -> exploreService.createFilter("filterId",
                "filterName", "description", parentDirectoryUuid));
        String message = throwable.getMessage();
        assertEquals(creatingErrorMessage, message);
        assertEquals(1, throwable.getSuppressed().length);
        assertEquals(deletingErrorMessage, throwable.getSuppressed()[0].getMessage());

        ArgumentCaptor<UUID> createdFilterId = ArgumentCaptor.forClass(UUID.class);
        verify(filterRestService, times(1)).insertFilter(any(), createdFilterId.capture());
        verify(filterService, times(1)).delete(createdFilterId.getValue());
        reset(filterService);
    }
}
