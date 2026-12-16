/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.dto.elasticsearch;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.gridsuite.explore.server.elasticsearch.ESConfig;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.elasticsearch.annotations.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * elasticsearch referencing data, used in gridexplore searches.
 * Directory data of an element, as published by the directory-server for its indexation.
 *
 * @author Mathieu Deharbe <mathieu.deharbe at rte-france.com>
 */
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@Setter
@Getter
@ToString
@EqualsAndHashCode
@Schema(description = "Directory element infos")
@Document(indexName = ESConfig.DIRECTORY_ELEMENT_INFOS_INDEX_NAME)
@Setting(settingPath = "elasticsearch_settings.json")
@TypeAlias(value = "DirectoryElementInfos")
public class ElementIndexationInfos {
    @Id
    private UUID id;

    @MultiField(
            mainField = @Field(name = "name", type = FieldType.Text),
            otherFields = {
                @InnerField(suffix = "fullascii", type = FieldType.Keyword, normalizer = "fullascii"),
                @InnerField(suffix = "raw", type = FieldType.Keyword)
            }
    )
    private String name;

    // the parent directory uuid, or the element uuid itself for a root directory
    private UUID parentId;

    private String type;

    private String owner;

    @Field(type = FieldType.Long)
    private long subdirectoriesCount;

    @Field(type = FieldType.Date, format = DateFormat.date_time)
    Instant lastModificationDate;

    // names of the ancestors of the element, from the root directory to the parent directory
    private List<String> pathName;

    // uuids of the ancestors of the element, from the root directory to the parent directory
    private List<UUID> pathUuid;
}
