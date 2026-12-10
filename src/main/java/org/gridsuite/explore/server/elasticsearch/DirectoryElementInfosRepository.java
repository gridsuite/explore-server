/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.elasticsearch;

import org.gridsuite.explore.server.dto.elasticsearch.DirectoryElementInfos;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;

import java.util.UUID;

// TODO : renommer pour retirer Directory et ajouter Elasticsearch ??
/**
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
public interface DirectoryElementInfosRepository extends ElasticsearchRepository<DirectoryElementInfos, UUID> {
}
