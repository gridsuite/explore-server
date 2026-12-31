/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services.modification;

import org.gridsuite.explore.server.dto.DirectoryElementType;
import org.gridsuite.explore.server.dto.ElementAttributes;
import org.gridsuite.explore.server.dto.elasticsearch.ElementIndexationInfos;
import org.gridsuite.explore.server.services.AbstractElementService;
import org.gridsuite.explore.server.services.NotificationService;
import org.gridsuite.explore.server.services.directory.DirectoryRestService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.gridsuite.explore.server.dto.DirectoryElementType.MODIFICATION;

/**
 * @author David Braquart <david.braquart at rte-france.com>
 */
@Service
public class NetworkModificationService extends AbstractElementService {
    private final NotificationService notificationService;
    private final NetworkModificationRestService networkModificationRestService;

    public NetworkModificationService(NotificationService notificationService, NetworkModificationRestService networkModificationRestService, DirectoryRestService directoryRestService) {
        super(directoryRestService);
        this.notificationService = notificationService;
        this.networkModificationRestService = networkModificationRestService;
    }

    @Override
    public List<DirectoryElementType> getElementTypes() {
        return List.of(MODIFICATION);
    }

    @Override
    public void delete(UUID id) {
        networkModificationRestService.delete(id);
    }

    @Override
    public List<Map<String, Object>> getMetadata(List<UUID> modificationUuids) {
        return networkModificationRestService.getMetadata(modificationUuids);
    }

    @Override
    public void updateElement(UUID modificationToNotifyId, ElementAttributes elementAttributes) {
        // modificationToNotifyId can be the id of the shared parent modification
        // elementAttributes.getElementUuid() is the real id of the network modification to update
        networkModificationRestService.updateModificationNameAndDescription(
                elementAttributes.getElementUuid(), elementAttributes.getElementName(), elementAttributes.getDescription());
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        notificationService.emitElementMetadataUpdated(modificationToNotifyId, userId);
    }

    @Override
    public ElementAttributes addSpecificMetadata(ElementAttributes basicMetadata, Map<String, Object> specificMetadataItem) {
        // for network modifications, base metadata name and description are overriden by the specific metadata
        if (specificMetadataItem != null) {
            if (specificMetadataItem.get(NetworkModificationRestService.NAME) != null) {
                basicMetadata.setElementName(specificMetadataItem.get(NetworkModificationRestService.NAME).toString());
            }
            if (specificMetadataItem.get(NetworkModificationRestService.DESCRIPTION) != null) {
                basicMetadata.setDescription(specificMetadataItem.get(NetworkModificationRestService.DESCRIPTION).toString());
            }
        }
        basicMetadata.setSpecificMetadata(specificMetadataItem);
        return basicMetadata;
    }

    @Override
    public Map<UUID, String> getNames(List<UUID> ids) {
        List<Map<String, Object>> metadataList = networkModificationRestService.getMetadata(ids);
        return metadataList.stream()
                .filter(metadata -> metadata.get("id") != null && metadata.get(NetworkModificationRestService.NAME) != null)
                .collect(Collectors.toMap(
                        metadata -> UUID.fromString(metadata.get("id").toString()),
                        metadata -> metadata.get(NetworkModificationRestService.NAME).toString()));
    }

    @Override
    public List<ElementIndexationInfos> overrideIndexationInfos(List<ElementIndexationInfos> elementIndexationInfos) {
        Map<UUID, String> namesByIds = getNames(elementIndexationInfos.stream().map(ElementIndexationInfos::getId).toList());
        elementIndexationInfos.forEach(indexationInfos -> indexationInfos.setName(namesByIds.get(indexationInfos.getId())));
        return elementIndexationInfos;
    }

    @Override
    public List<ElementAttributes> overrideElementsAttributes(List<ElementAttributes> elementsAttributes) {
        List<UUID> modificationUuids = elementsAttributes.stream().map(ElementAttributes::getElementUuid).toList();
        List<Map<String, Object>> specificServiceMetadataList = getMetadata(modificationUuids);

        modificationUuids.forEach(modificationUuid -> {
            Map<String, Object> specificServiceMetadata = specificServiceMetadataList.stream()
                    .filter(metadata ->
                            metadata.get("id").equals(modificationUuid.toString()))
                    .findFirst().orElse(null);
            ElementAttributes elementAttributes = elementsAttributes.stream()
                    .filter(attributes -> attributes.getElementUuid().equals(modificationUuid))
                    .findFirst().orElse(null);
            if (specificServiceMetadata != null && elementAttributes != null) {
                if (specificServiceMetadata.get(NetworkModificationRestService.NAME) != null) {
                    elementAttributes.setElementName(specificServiceMetadata.get(NetworkModificationRestService.NAME).toString());
                }
                if (specificServiceMetadata.get(NetworkModificationRestService.DESCRIPTION) != null) {
                    elementAttributes.setDescription(specificServiceMetadata.get(NetworkModificationRestService.DESCRIPTION).toString());
                }
            }
        });

        return elementsAttributes;
    }
}
