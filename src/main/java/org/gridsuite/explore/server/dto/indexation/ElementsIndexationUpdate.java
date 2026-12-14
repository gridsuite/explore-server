/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.dto.indexation;

import java.util.List;
import java.util.UUID;

/**
 * Payload of the indexation messages published by the directory-server : elements to (re)index and elements to remove from the index.
 * An element never appears in both lists of the same message.
 *
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
public record ElementsIndexationUpdate(
        List<ElementIndexationInfos> elementsToIndex,
        List<UUID> elementsUuidsToDelete
) { }
