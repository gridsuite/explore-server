/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkspaceInfos(String name, List<JsonNode> panels, List<ExportedElementInfos> filters) {
}
