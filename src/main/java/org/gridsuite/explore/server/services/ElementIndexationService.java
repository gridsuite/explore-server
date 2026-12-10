/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.elasticsearch.DirectoryElementInfos;
import org.gridsuite.explore.server.dto.indexation.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.indexation.ElementsIndexationUpdate;
import org.gridsuite.explore.server.elasticsearch.DirectoryElementInfosRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Maintains the directory elements index from the changes published by the directory-server.
 * <p>
 * Before indexation, the directory data of the elements are overridden by the data held by the server of their type
 * when those data are not stored in the directory-server (ex : the name of a MODIFICATION).
 *
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@Service
public class ElementIndexationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ElementIndexationService.class);

    // limits the size of the requests sent to the servers holding the overriding data (the uuids are sent in the url)
    static final int OVERRIDE_PARTITION_SIZE = 100;

    private final DirectoryElementInfosRepository directoryElementInfosRepository;

    private final ExploreService exploreService;

    public ElementIndexationService(DirectoryElementInfosRepository directoryElementInfosRepository, ExploreService exploreService) {
        this.directoryElementInfosRepository = directoryElementInfosRepository;
        this.exploreService = exploreService;
    }

    public void updateIndex(ElementsIndexationUpdate elementsIndexationUpdate) {
        List<ElementIndexationInfos> elementsToIndex = elementsIndexationUpdate.elementsToIndex();
        if (elementsToIndex != null && !elementsToIndex.isEmpty()) {
            directoryElementInfosRepository.saveAll(toIndexedElements(elementsToIndex));
        }
        List<UUID> elementsUuidsToDelete = elementsIndexationUpdate.elementsUuidsToDelete();
        if (elementsUuidsToDelete != null && !elementsUuidsToDelete.isEmpty()) {
            directoryElementInfosRepository.deleteAllById(elementsUuidsToDelete);
        }
    }

    private List<DirectoryElementInfos> toIndexedElements(List<ElementIndexationInfos> elements) {
        Map<UUID, String> overriddenNames = new HashMap<>();
        elements.stream()
                .collect(Collectors.groupingBy(ElementIndexationInfos::type))
                .forEach((type, elementsOfType) -> overriddenNames.putAll(getOverriddenNames(type, elementsOfType)));

        return elements.stream()
                .map(element -> toIndexedElement(element, overriddenNames.getOrDefault(element.id(), element.name())))
                .toList();
    }

    private static DirectoryElementInfos toIndexedElement(ElementIndexationInfos element, String name) {
        return DirectoryElementInfos.builder()
                .id(element.id())
                .name(name)
                .parentId(element.parentId())
                .type(element.type())
                .owner(element.owner())
                .lastModificationDate(element.lastModificationDate())
                .pathUuid(element.pathUuid())
                .pathName(element.pathName())
                .build();
    }

    /**
     * TODO : tout ça est très spécifique... -> ça devrait être plus générique, pas spécialement sur le name et via polymrphisme
     * @return the names of the elements overridden by the server of their type, indexed by element uuid
     */
    private Map<UUID, String> getOverriddenNames(String type, List<ElementIndexationInfos> elements) {
        AbstractElementService elementService = getElementService(type);
        if (elementService == null) {
            return Map.of();
        }
        Map<UUID, String> overriddenNames = new HashMap<>();
        for (int i = 0; i < elements.size(); i += OVERRIDE_PARTITION_SIZE) {
            List<ElementIndexationInfos> partition = elements.subList(i, Math.min(i + OVERRIDE_PARTITION_SIZE, elements.size()));
            try {
                List<ElementAttributes> elementsAttributes = partition.stream()
                        .map(element -> new ElementAttributes(element.id(), element.name(), element.type(), element.owner(), 0L, null))
                        .collect(Collectors.toList());
                elementService.overrideElementsAttributes(elementsAttributes).stream()
                        .filter(elementAttributes -> elementAttributes.getElementName() != null)
                        .forEach(elementAttributes -> overriddenNames.put(elementAttributes.getElementUuid(), elementAttributes.getElementName()));
            } catch (Exception e) {
                // the structural changes (path, parent...) must be indexed anyway : the elements are indexed with their directory data
                LOGGER.error("Failed to override the directory data of {} elements of type {} : they are indexed with their directory data",
                        partition.size(), type, e);
            }
        }
        return overriddenNames;
    }

    private AbstractElementService getElementService(String type) {
        try {
            return exploreService.getElementService(type);
        } catch (IllegalArgumentException e) {
            // type unknown by the explore-server : nothing to override
            return null;
        }
    }
}
