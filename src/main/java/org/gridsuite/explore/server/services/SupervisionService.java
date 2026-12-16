/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import org.gridsuite.explore.server.dto.elasticsearch.ElementIndexationInfos;
import org.gridsuite.explore.server.elasticsearch.ElasticsearchElementsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */
@Service
public class SupervisionService {
    private static final Logger LOGGER = LoggerFactory.getLogger(SupervisionService.class);
    private final ExploreService exploreService;
    private final String directoryServerBaseUri;
    private final RestClient restClient;
    private final ElasticsearchElementsRepository elasticsearchElementsRepository;
    private final ElasticsearchOperations elasticsearchOperations;

    private static final String DIRECTORY_SERVER_API_VERSION = "v1";
    private static final String DELIMITER = "/";
    private static final String SUPERVISION_PATH = DELIMITER + "supervision";
    private static final String ELEMENTS_SERVER_ROOT_PATH = DELIMITER + DIRECTORY_SERVER_API_VERSION + DELIMITER + SUPERVISION_PATH + DELIMITER
        + "elements";
    private static final String REINDEX_ELEMENTS_PATH = DELIMITER + DIRECTORY_SERVER_API_VERSION + SUPERVISION_PATH + DELIMITER + "elements" + DELIMITER + "reindex";

    public SupervisionService(ExploreService exploreService,
                              RestClient restClient,
                              RemoteServicesProperties remoteServicesProperties,
                              ElasticsearchElementsRepository elasticsearchElementsRepository,
                              ElasticsearchOperations elasticsearchOperations,
                             @Value("${gridsuite.services.directory-server.base-uri:http://directory-server/}") String directoryServerBaseUri) {
        this.exploreService = exploreService;
        this.directoryServerBaseUri = directoryServerBaseUri;
        this.restClient = restClient;
        this.elasticsearchElementsRepository = elasticsearchElementsRepository;
        this.elasticsearchOperations = elasticsearchOperations;
    }

    public void deleteElements(List<UUID> uuids) {
        uuids.forEach(id -> {
            try {
                exploreService.delete(id);
            } catch (Exception e) {
                // if deletion fails (element does not exist, server is down...), the process keeps proceeding to at least delete references in directory-server
                // orphan elements will be deleted in a dedicated script
                LOGGER.error(e.toString(), e);
            }
        });
        deleteDirectoryElements(uuids);
    }

    // DOES NOT CHECK OWNER BEFORE DELETING
    private void deleteDirectoryElements(List<UUID> elementUuids) {
        var ids = elementUuids.stream().map(UUID::toString).collect(Collectors.joining(","));
        String path = UriComponentsBuilder
            .fromPath(ELEMENTS_SERVER_ROOT_PATH)
            .queryParam("ids", ids)
            .buildAndExpand()
            .toUriString();

        restClient.delete()
            .uri(directoryServerBaseUri + path)
            .retrieve()
            .toBodilessEntity();
    }

    public long getIndexedElementsCount() {
        return elasticsearchElementsRepository.count();
    }

    public void recreateElementsIndex() {
        IndexOperations indexOperations = elasticsearchOperations.indexOps(ElementIndexationInfos.class);
        boolean isDeleted = indexOperations.delete();
        if (!isDeleted) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to delete elements ElasticSearch index");
        }

        boolean isCreated = indexOperations.createWithMapping();
        if (!isCreated) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to create elements ElasticSearch index");
        }
    }

    /**
     * asks the directory-server to publish all its elements : they are indexed asynchronously, when the messages are consumed
     */
    public void reindexElements() {
        restClient.post()
            .uri(directoryServerBaseUri + REINDEX_ELEMENTS_PATH)
            .retrieve()
            .toBodilessEntity();
    }
}
