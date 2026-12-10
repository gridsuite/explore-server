package org.gridsuite.explore.server;

import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.elasticsearch.DirectoryElementInfos;
import org.gridsuite.explore.server.elasticsearch.DirectoryElementInfosRepository;
import org.gridsuite.explore.server.services.ExploreService;
import org.gridsuite.explore.server.services.SupervisionService;
import org.gridsuite.explore.server.services.directory.DirectoryService;
import org.gridsuite.explore.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */
@SpringBootTest
@DisableElasticsearch
class SupervisionTest {
    @Autowired
    private SupervisionService supervisionService;

    @MockitoBean
    private DirectoryService directoryService;
    @MockitoBean
    private ExploreService exploreService;

    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    private RestClient restClient;

    @MockitoBean
    private DirectoryElementInfosRepository directoryElementInfosRepository;

    @MockitoBean
    private ElasticsearchOperations elasticsearchOperations;

    @MockitoBean
    private IndexOperations indexOperations;

    private final ElementAttributes filter = new ElementAttributes(UUID.randomUUID(), "filter", "FILTER", "userId", 0L, null);
    private final ElementAttributes study = new ElementAttributes(UUID.randomUUID(), "study", "STUDY", "userId", 0L, null);

    @Test
    void testDeleteElements() {
        List<UUID> uuidsToDelete = List.of(filter.getElementUuid(), study.getElementUuid());
        supervisionService.deleteElements(uuidsToDelete);
        // deletions of both elements with foreach towards respective microservice
        verify(exploreService, times(1)).delete(filter.getElementUuid());
        verify(exploreService, times(1)).delete(study.getElementUuid());
        // deletions of both elements in directory server
        verify(restClient).delete();
    }

    @Test
    void testDeleteElementsWithErrors() {
        List<UUID> uuidsToDelete = List.of(filter.getElementUuid(), study.getElementUuid());
        // one deletion will fail, this test checks deletions does not stop even when one of them is throwing       an exception
        doThrow(new RuntimeException("An error occured when deleting filter")).when(exploreService).delete(filter.getElementUuid());

        supervisionService.deleteElements(uuidsToDelete);
        // deletions of both elements with foreach towards respective microservice
        verify(exploreService, times(1)).delete(filter.getElementUuid());
        verify(exploreService, times(1)).delete(study.getElementUuid());
        // deletions of both elements in directory server
        verify(restClient).delete();
    }

    @Test
    void testGetElementsIndexNameAndElasticsearchHost() {
        assertEquals("directory-elements", supervisionService.getElementsIndexName());
        assertTrue(supervisionService.getElasticsearchHost().matches(".+:\\d+"));
    }

    @Test
    void testGetElementInfosCount() {
        when(directoryElementInfosRepository.count()).thenReturn(4L);
        assertEquals(4, supervisionService.getIndexedElementsCount());
        verify(directoryElementInfosRepository, times(1)).count();
    }

    @Test
    void testRecreateIndexThrowsExceptionWhenDeleteFails() {
        when(elasticsearchOperations.indexOps(DirectoryElementInfos.class)).thenReturn(indexOperations);
        when(indexOperations.delete()).thenReturn(false);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> {
            supervisionService.recreateElementsIndex();
        });

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getStatusCode());
        assertEquals("Failed to delete elements ElasticSearch index", exception.getReason());
        verify(elasticsearchOperations, times(1)).indexOps(DirectoryElementInfos.class);
        verify(indexOperations, times(1)).delete();
        verify(indexOperations, never()).createWithMapping();
    }

    @Test
    void testRecreateIndexThrowsExceptionWhenCreateFails() {
        when(elasticsearchOperations.indexOps(DirectoryElementInfos.class)).thenReturn(indexOperations);
        when(indexOperations.delete()).thenReturn(true);
        when(indexOperations.createWithMapping()).thenReturn(false);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> {
            supervisionService.recreateElementsIndex();
        });

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getStatusCode());
        assertEquals("Failed to create elements ElasticSearch index", exception.getReason());
        verify(elasticsearchOperations, times(1)).indexOps(DirectoryElementInfos.class);
        verify(indexOperations, times(1)).delete();
        verify(indexOperations, times(1)).createWithMapping();
    }

    @Test
    void recreateIndexSuccess() {
        when(elasticsearchOperations.indexOps(DirectoryElementInfos.class)).thenReturn(indexOperations);
        when(indexOperations.delete()).thenReturn(true);
        when(indexOperations.createWithMapping()).thenReturn(true);

        supervisionService.recreateElementsIndex();

        verify(elasticsearchOperations, times(1)).indexOps(DirectoryElementInfos.class);
        verify(indexOperations, times(1)).delete();
        verify(indexOperations, times(1)).createWithMapping();
    }

    @Test
    void testReindexElements() {
        // the reindexation is asked to the directory-server, which publishes all its elements
        supervisionService.reindexElements();
        verify(restClient).post();
    }

    @AfterEach
    void verifyNoMoreInteractionsMocks() {
        verifyNoMoreInteractions(restClient);
        verifyNoMoreInteractions(directoryService);
        verifyNoMoreInteractions(directoryElementInfosRepository);
        verifyNoMoreInteractions(elasticsearchOperations);
        verifyNoMoreInteractions(indexOperations);
    }
}
