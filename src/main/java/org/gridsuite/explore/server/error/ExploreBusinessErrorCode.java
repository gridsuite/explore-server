/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.error;

import com.powsybl.ws.commons.error.BusinessErrorCode;

/**
 * @author Mohamed Ben-rejeb {@literal <mohamed.ben-rejeb at rte-france.com>}
 *
 * Business error codes emitted by the explore service.
 */
public enum ExploreBusinessErrorCode implements BusinessErrorCode {
    EXPLORE_MAX_ELEMENTS_EXCEEDED("explore.maxElementsExceeded"),
    ELEMENT_ALREADY_EXISTS("explore.modificationElementAlreadyExists"),
    IMPORT_STUDY_FAILED("explore.importStudyFailed"),
    DIRECTORY_ELEMENT_NAME_CONFLICT("directory.elementNameConflict"),
    ROOT_NETWORK_TAGS_IN_USE("explore.rootNetworkTagsInUse");

    private final String code;

    ExploreBusinessErrorCode(String code) {
        this.code = code;
    }

    public String value() {
        return code;
    }
}
