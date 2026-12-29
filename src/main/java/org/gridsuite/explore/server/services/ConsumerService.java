/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import org.gridsuite.explore.server.dto.elasticsearch.ElementIndexationInfos;
import org.gridsuite.explore.server.dto.elasticsearch.IndexationAction;
import org.gridsuite.explore.server.services.elasticsearch.ElementIndexationService;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Consumer;

/**
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@Service
public class ConsumerService {
    public static final String HEADER_INDEXATION_ACTION = "action";

    private final ElementIndexationService elementIndexationService;

    public ConsumerService(ElementIndexationService elementIndexationService) {
        this.elementIndexationService = elementIndexationService;
    }

    @Bean
    public Consumer<Message<List<ElementIndexationInfos>>> consumeElementsIndexation() {
        return message -> {
            List<ElementIndexationInfos> indexationInfos = message.getPayload();
            IndexationAction action = IndexationAction.valueOf(String.valueOf(message.getHeaders().get(HEADER_INDEXATION_ACTION)));
            switch (action) {
                case ADD -> elementIndexationService.addAll(indexationInfos);
                case DELETE -> elementIndexationService.deleteAll(indexationInfos);
                default -> throw new IllegalStateException("Unexpected action: " + action);
            }
        };
    }
}
