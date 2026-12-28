/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.explore.server.dto.elasticsearch.ElementsIndexationUpdate;
import org.gridsuite.explore.server.services.elasticsearch.ElementIndexationService;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;

import java.io.UncheckedIOException;
import java.util.function.Consumer;

/**
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@Service
public class ConsumerService {
    private final ElementIndexationService elementIndexationService;

    private final ObjectMapper objectMapper;

    public ConsumerService(ElementIndexationService elementIndexationService, ObjectMapper objectMapper) {
        this.elementIndexationService = elementIndexationService;
        this.objectMapper = objectMapper;
    }

    @Bean
    public Consumer<Message<String>> consumeElementsIndexation() {
        return message -> {
            try {
                elementIndexationService.updateIndex(objectMapper.readValue(message.getPayload(), ElementsIndexationUpdate.class));
            } catch (JsonProcessingException e) {
                throw new UncheckedIOException("Invalid elements indexation message", e);
            }
        };
    }
}
