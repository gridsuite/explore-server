/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.explore.server.services;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.powsybl.ws.commons.SecuredZipInputStream;
import org.apache.commons.io.FileUtils;
import org.gridsuite.explore.server.dto.*;
import org.gridsuite.explore.server.error.ExploreException;
import org.gridsuite.explore.server.services.cases.CaseRestService;
import org.gridsuite.explore.server.services.contingency.ContingencyListRestService;
import org.gridsuite.explore.server.services.contingency.ContingencyListService;
import org.gridsuite.explore.server.services.filter.FilterRestService;
import org.gridsuite.explore.server.services.filter.FilterService;
import org.gridsuite.explore.server.services.modification.NetworkModificationRestService;
import org.gridsuite.explore.server.services.parameters.ParametersRestService;
import org.gridsuite.explore.server.services.spreadsheet.SpreadsheetConfigCollectionRestService;
import org.gridsuite.explore.server.services.spreadsheet.SpreadsheetConfigCollectionService;
import org.gridsuite.explore.server.services.study.StudyRestService;
import org.gridsuite.explore.server.services.study.StudyService;
import org.gridsuite.explore.server.utils.ParametersType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;

import static org.gridsuite.explore.server.dto.DirectoryElementType.*;
import static org.gridsuite.explore.server.error.ExploreBusinessErrorCode.IMPORT_STUDY_FAILED;

/**
 * @author Ghazwa Rehili <ghazwa.rehili at rte-france.com>
 */
@Service
public class StudyImportService {

    private static final Logger LOGGER = LoggerFactory.getLogger(StudyImportService.class);

    public static final long MAX_UNCOMPRESSED_ARCHIVE_SIZE = 10000000000L;
    public static final int MAX_ARCHIVE_ENTRIES = 5000;
    public static final String TREE_EXPORT_FILE = "tree.json";
    public static final String CASES_DIR = "cases";
    public static final String PARAMETERS_DIR = "computationParameters";
    public static final String FILTERS_FILE = "filters.json";
    public static final String CONTINGENCY_LISTS_FILE = "contingencyList.json";
    private static final String IDENTIFIERS_CONTINGENCY_LIST_TYPE = "IDENTIFIERS";
    private static final String FILTERS_CONTINGENCY_LIST_TYPE = "FILTERS";
    public static final String MODIFICATIONS_DIR = "networkModifications";
    public static final String LOAD_FLOW_PARAMETERS_FILE = "loadFlowParameters.json";
    public static final String SPREADSHEET_CONFIG_COLLECTION_FILE = "spreadsheetConfigCollection.json";
    public static final String SPREADSHEETS_DIR = "spreadsheets";
    public static final String SPREADSHEET_CONFIG_COLLECTION_ELEMENT_NAME = "spreadsheetConfigCollection";
    public static final String COMPUTATION_PARAMETERS = "computationParameters";
    public static final String APPLY_MODIFICATIONS = "applyModifications";
    public static final String JSON = ".json";
    public static final String TYPE = "type";
    private static final String ID = "id";
    private static final String MODIFICATION_REFERENCE_TYPE = "MODIFICATION_REFERENCE";
    private static final String REFERENCED_ID = "referencedId";
    private static final String REFERENCED_INFOS = "referencedInfos";
    private static final String MODIFICATIONS_INFOS = "modificationsInfos";
    private static final String VOLTAGE_INITIALIZATION = "VOLTAGE_INITIALIZATION";
    public static final String LOAD_FLOW = "LOAD_FLOW";
    public static final String SHORT_CIRCUIT = "SHORT_CIRCUIT";
    public static final String SECURITY_ANALYSIS = "SECURITY_ANALYSIS";
    public static final String SENSITIVITY_ANALYSIS = "SENSITIVITY_ANALYSIS";
    public static final String PCC_MIN = "PCC_MIN";
    // exported computation type -> study-server path used to set the study parameters
    private static final Map<String, String> COMPUTATION_TYPE_TO_STUDY_PATH = Map.of(
            LOAD_FLOW, "loadflow",
            SHORT_CIRCUIT, "short-circuit-analysis",
            VOLTAGE_INITIALIZATION, "voltage-init",
            SECURITY_ANALYSIS, "security-analysis",
            SENSITIVITY_ANALYSIS, "sensitivity-analysis",
            PCC_MIN, "pcc-min"
    );

    private final CaseRestService caseRestService;
    private final StudyRestService studyRestService;
    private final StudyService studyService;
    private final ObjectMapper objectMapper;
    private final ExploreService exploreService;
    private final FilterService filterService;
    private final FilterRestService filterRestService;
    private final ContingencyListService contingencyListService;
    private final ContingencyListRestService contingencyListRestService;
    private final ParametersRestService parametersRestService;
    private final NetworkModificationRestService networkModificationRestService;
    private final SpreadsheetConfigCollectionRestService spreadsheetConfigCollectionRestService;
    private final SpreadsheetConfigCollectionService spreadsheetConfigCollectionService;

    public StudyImportService(CaseRestService caseRestService, StudyRestService studyRestService, StudyService studyService,
                              ObjectMapper objectMapper, ExploreService exploreService,
                              FilterService filterService, FilterRestService filterRestService, ContingencyListService contingencyListService, ContingencyListRestService contingencyListRestService,
                              ParametersRestService parametersRestService, NetworkModificationRestService networkModificationRestService,
                              SpreadsheetConfigCollectionRestService spreadsheetConfigCollectionRestService,
                              SpreadsheetConfigCollectionService spreadsheetConfigCollectionService) {
        this.caseRestService = caseRestService;
        this.studyRestService = studyRestService;
        this.studyService = studyService;
        this.objectMapper = objectMapper;
        this.exploreService = exploreService;
        this.filterService = filterService;
        this.filterRestService = filterRestService;
        this.contingencyListService = contingencyListService;
        this.contingencyListRestService = contingencyListRestService;
        this.parametersRestService = parametersRestService;
        this.networkModificationRestService = networkModificationRestService;
        this.spreadsheetConfigCollectionRestService = spreadsheetConfigCollectionRestService;
        this.spreadsheetConfigCollectionService = spreadsheetConfigCollectionService;
    }

    /**
     * Import a study from an archive synchronously
     * @param archiveFile the zip archive file
     * @param studyName the name for the new study
     * @param description the description for the new study
     * @param parentDirectoryUuid the parent directory UUID
     */
    public UUID importStudy(MultipartFile archiveFile, String studyName, String description, UUID parentDirectoryUuid) {
        Path tempDir = null;
        try {
            tempDir = extractArchiveToDisk(archiveFile);

            TreeExportInfos treeExportInfos = objectMapper.readValue(tempDir.resolve(TREE_EXPORT_FILE).toFile(), TreeExportInfos.class);
            if (treeExportInfos.getRootNetworks() == null || treeExportInfos.getRootNetworks().isEmpty()) {
                throw new ExploreException(IMPORT_STUDY_FAILED, "No root networks found in archive");
            }
            Map<UUID, UUID> oldGroupUuidsToNewGroupUuids = new HashMap<>();
            treeExportInfos.setNodeTree(replaceModificationGroupUuids(treeExportInfos.getNodeTree(), oldGroupUuidsToNewGroupUuids));
            List<String> rootNetworkTags = treeExportInfos.getRootNetworks().stream().map(RootNetworkExportInfos::tag).filter(Objects::nonNull).toList();
            Set<UUID> existingSharedModificationUuids = getExistingSharedModifications(tempDir.resolve(MODIFICATIONS_DIR), oldGroupUuidsToNewGroupUuids.keySet(), rootNetworkTags);
            createCases(treeExportInfos, tempDir.resolve(CASES_DIR), parentDirectoryUuid, description);
            UUID studyUuid = createStudy(treeExportInfos, studyName, parentDirectoryUuid, description);
            Map<UUID, UUID> oldUuidsToNewUuids = new HashMap<>();
            importFilters(tempDir, oldUuidsToNewUuids, parentDirectoryUuid, description);
            importContingencyLists(tempDir.resolve(PARAMETERS_DIR), oldUuidsToNewUuids, parentDirectoryUuid, description);
            importComputationParametersFiles(tempDir.resolve(PARAMETERS_DIR), studyUuid, oldUuidsToNewUuids);
            importNetworkModifications(tempDir.resolve(MODIFICATIONS_DIR), oldUuidsToNewUuids, oldGroupUuidsToNewGroupUuids, existingSharedModificationUuids);
            if (!existingSharedModificationUuids.isEmpty()) {
                List<UUID> newGroupUuids = List.copyOf(oldGroupUuidsToNewGroupUuids.values());
                // the shared modifications may miss some root network tags of the study
                rootNetworkTags.forEach(tag -> networkModificationRestService.addRootNetworkTag(newGroupUuids, tag));
                networkModificationRestService.createSharingLinks(newGroupUuids);
            }
            importSpreadsheetConfigCollection(tempDir.resolve(SPREADSHEETS_DIR), studyUuid, oldUuidsToNewUuids, parentDirectoryUuid, description);
            return studyUuid;
        } catch (Exception e) {
            exploreService.delete(parentDirectoryUuid);
            throw new ExploreException(IMPORT_STUDY_FAILED, "Error while importing study '" + studyName + "': " + e.getMessage(), e);
        } finally {
            try {
                if (tempDir != null && Files.exists(tempDir)) {
                    FileUtils.deleteDirectory(tempDir.toFile());
                }
            } catch (IOException e) {
                LOGGER.error("Error cleaning up temporary directory: " + tempDir, e);
            }
        }
    }

    private Path extractArchiveToDisk(MultipartFile archiveFile) throws IOException {
        FileAttribute<Set<PosixFilePermission>> attr = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
        Path tempDir = Files.createTempDirectory("study-import-", attr);
        try (SecuredZipInputStream zipIn = new SecuredZipInputStream(archiveFile.getInputStream(), MAX_ARCHIVE_ENTRIES, MAX_UNCOMPRESSED_ARCHIVE_SIZE)) {
            ZipEntry entry;
            while ((entry = zipIn.getNextEntry()) != null) {
                Path outputPath = tempDir.resolve(entry.getName()).normalize();
                if (!outputPath.startsWith(tempDir)) {
                    throw new IOException("Zip entry is outside of the target directory: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(outputPath);
                } else {
                    if (outputPath.getParent() != null) {
                        Files.createDirectories(outputPath.getParent());
                    }
                    Files.copy(zipIn, outputPath, StandardCopyOption.REPLACE_EXISTING);
                }
                zipIn.closeEntry();
            }
        }
        return tempDir;
    }

    private void createCases(TreeExportInfos treeExportInfos, Path casesDir, UUID parentDirectoryUuid, String description) {
        treeExportInfos.getRootNetworks().forEach(rootNetwork -> {
            CaseInfos caseInfos = rootNetwork.caseInfos();
            Path caseFile = casesDir.resolve(caseInfos.getCaseUuid().toString()).resolve(caseInfos.getCaseName()).normalize();
            UUID newCaseUuid = caseRestService.importFileCase(caseFile.toFile());
            ElementAttributes caseElementAttributes = new ElementAttributes(newCaseUuid, caseInfos.getCaseName(), CASE.name(), 0L, description);
            exploreService.createDirectoryElementWithNewNameOrDeleteElement(caseElementAttributes, parentDirectoryUuid, caseRestService::delete);
            caseInfos.setCaseUuid(newCaseUuid);
        });
    }

    private UUID createStudy(TreeExportInfos treeExportInfos, String studyName, UUID parentDirectoryUuid, String description) {
        UUID createdStudyUuid = UUID.randomUUID();
        treeExportInfos.setStudyUuid(createdStudyUuid);
        ElementAttributes elementAttributes = new ElementAttributes(createdStudyUuid, studyName, STUDY.name(), 0L, description, DirectoryElementStatus.CREATING);
        studyRestService.importStudy(treeExportInfos);
        exploreService.createDirectoryElementOrDeleteElement(elementAttributes, parentDirectoryUuid, studyService::delete);
        return createdStudyUuid;
    }

    private NodeTreeExportInfos replaceModificationGroupUuids(NodeTreeExportInfos node, Map<UUID, UUID> oldGroupUuidsToNewGroupUuids) {
        if (node == null) {
            return null;
        }
        UUID newGroupUuid = null;
        if (node.modificationGroupUuid() != null) {
            newGroupUuid = UUID.randomUUID();
            oldGroupUuidsToNewGroupUuids.put(node.modificationGroupUuid(), newGroupUuid);
        }
        List<NodeTreeExportInfos> children = null;
        if (node.children() != null) {
            children = new ArrayList<>();
            for (NodeTreeExportInfos child : node.children()) {
                children.add(replaceModificationGroupUuids(child, oldGroupUuidsToNewGroupUuids));
            }
        }
        return new NodeTreeExportInfos(node.name(), node.type(), newGroupUuid, node.nodeType(), children);
    }

    private void importFilters(Path tempDir, Map<UUID, UUID> oldUuidsToNewUuids, UUID parentDirectoryUuid, String description) {
        Map<UUID, ExportedElementInfos> filtersByUuid = new LinkedHashMap<>();
        for (String directory : List.of(PARAMETERS_DIR, MODIFICATIONS_DIR, SPREADSHEETS_DIR)) {
            for (ExportedElementInfos filter : readExportedElements(tempDir.resolve(directory).resolve(FILTERS_FILE))) {
                filtersByUuid.putIfAbsent(filter.uuid(), filter);
            }
        }
        List<ExportedElementInfos> filters = new ArrayList<>(filtersByUuid.values());
        addNewUuids(filters, oldUuidsToNewUuids);
        for (ExportedElementInfos filter : filters) {
            UUID newFilterUuid = oldUuidsToNewUuids.get(filter.uuid());
            filterRestService.insertFilter(replaceWithNewUuids(filter.content().toString(), oldUuidsToNewUuids), newFilterUuid);
            createDirectoryElement(filter, newFilterUuid, FILTER.name(), parentDirectoryUuid, description, filterService::delete);
        }
    }

    private void importContingencyLists(Path parametersDir, Map<UUID, UUID> oldUuidsToNewUuids, UUID parentDirectoryUuid, String description) {
        List<ExportedElementInfos> contingencyLists = readExportedElements(parametersDir.resolve(CONTINGENCY_LISTS_FILE));
        addNewUuids(contingencyLists, oldUuidsToNewUuids);
        for (ExportedElementInfos contingencyList : contingencyLists) {
            UUID newContingencyListUuid = oldUuidsToNewUuids.get(contingencyList.uuid());
            String remappedContent = replaceWithNewUuids(contingencyList.content().toString(), oldUuidsToNewUuids);
            switch (contingencyList.content().path(TYPE).asText()) {
                case IDENTIFIERS_CONTINGENCY_LIST_TYPE -> contingencyListRestService.insertIdentifierContingencyList(newContingencyListUuid, remappedContent);
                case FILTERS_CONTINGENCY_LIST_TYPE -> contingencyListRestService.insertFilterBasedContingencyList(newContingencyListUuid, remappedContent);
                default -> throw new ExploreException(IMPORT_STUDY_FAILED, "Unknown type for contingency list " + contingencyList.uuid());
            }
            createDirectoryElement(contingencyList, newContingencyListUuid, CONTINGENCY_LIST.name(), parentDirectoryUuid, description, contingencyListService::delete);
        }
    }

    private void createDirectoryElement(ExportedElementInfos element, UUID newUuid, String type, UUID parentDirectoryUuid, String description, Consumer<UUID> rollback) {
        String name = Objects.requireNonNullElse(element.name(), element.uuid().toString());
        ElementAttributes elementAttributes = new ElementAttributes(newUuid, name, type, 0L, description);
        exploreService.createDirectoryElementWithNewNameOrDeleteElement(elementAttributes, parentDirectoryUuid, rollback);
    }

    private List<ExportedElementInfos> readExportedElements(Path file) {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(file.toFile(), new TypeReference<List<ExportedElementInfos>>() { });
        } catch (IOException e) {
            throw new ExploreException(IMPORT_STUDY_FAILED, "Error while reading " + file.getFileName() + ": " + e.getMessage(), e);
        }
    }

    private void addNewUuids(List<ExportedElementInfos> elements, Map<UUID, UUID> oldUuidsToNewUuids) {
        for (ExportedElementInfos element : elements) {
            oldUuidsToNewUuids.put(element.uuid(), UUID.randomUUID());
        }
    }

    private void importComputationParametersFiles(Path parametersDir, UUID studyUuid, Map<UUID, UUID> oldUuidsToNewUuids) throws IOException {
        for (Map.Entry<String, String> computation : COMPUTATION_TYPE_TO_STUDY_PATH.entrySet()) {
            Path file = parametersDir.resolve(computation.getKey() + JSON);
            if (Files.exists(file)) {
                String parameters = replaceWithNewUuids(Files.readString(file), oldUuidsToNewUuids);
                if (VOLTAGE_INITIALIZATION.equals(computation.getKey())) {
                    // the study voltage init parameters wrap the computation parameters, applyModifications is not exported and keeps its default value
                    parameters = objectMapper.writeValueAsString(Map.of(COMPUTATION_PARAMETERS, objectMapper.readTree(parameters), APPLY_MODIFICATIONS, true));
                }
                studyRestService.setStudyParameters(studyUuid, computation.getValue(), parameters);
            }
        }
    }

    private String replaceWithNewUuids(String content, Map<UUID, UUID> oldUuidsToNewUuids) {
        String result = content;
        for (Map.Entry<UUID, UUID> entry : oldUuidsToNewUuids.entrySet()) {
            result = result.replace(entry.getKey().toString(), entry.getValue().toString());
        }
        return result;
    }

    private void importNetworkModifications(Path modificationsDir, Map<UUID, UUID> oldUuidsToNewUuids, Map<UUID, UUID> oldGroupUuidsToNewGroupUuids,
                                            Set<UUID> existingSharedModificationUuids) throws IOException {
        importLoadFlowParameters(modificationsDir, oldUuidsToNewUuids);
        importModificationsGroups(modificationsDir, oldGroupUuidsToNewGroupUuids, oldUuidsToNewUuids, existingSharedModificationUuids);
    }

    /**
     * Collects the shared modifications referenced in the archive, keeps the ones that still exist and checks their
     * root network tags against the ones of the study.
     *
     * @return the uuids of the shared modifications that still exist
     */
    private Set<UUID> getExistingSharedModifications(Path modificationsDir, Set<UUID> groupUuids, List<String> rootNetworkTags) throws IOException {
        Set<UUID> sharedModificationUuids = new HashSet<>();
        for (UUID groupUuid : groupUuids) {
            Path file = modificationsDir.resolve(groupUuid + JSON);
            if (Files.exists(file)) {
                objectMapper.readTree(file.toFile()).forEach(modification -> collectSharedModifications(modification, sharedModificationUuids));
            }
        }
        if (sharedModificationUuids.isEmpty()) {
            return Set.of();
        }
        Set<UUID> existingUuids = networkModificationRestService.getMetadata(List.copyOf(sharedModificationUuids)).stream()
                .map(metadata -> UUID.fromString(metadata.get(ID).toString()))
                .collect(Collectors.toSet());
        networkModificationRestService.assertRootNetworkTagsAllowed(List.copyOf(existingUuids), rootNetworkTags);
        return existingUuids;
    }

    private static void collectSharedModifications(JsonNode modification, Set<UUID> sharedModificationUuids) {
        UUID sharedModificationUuid = getReferencedSharedModification(modification);
        if (sharedModificationUuid != null) {
            sharedModificationUuids.add(sharedModificationUuid);
        }
        modification.path(MODIFICATIONS_INFOS).forEach(content -> collectSharedModifications(content, sharedModificationUuids));
    }

    /**
     * @return the reference uuid of a shared modification
     */
    private static UUID getReferencedSharedModification(JsonNode modification) {
        return MODIFICATION_REFERENCE_TYPE.equals(modification.path(TYPE).asText())
                ? UUID.fromString(modification.path(REFERENCED_ID).asText())
                : null;
    }

    /**
     * Unshares the references for shared modifications that no longer exist, as when a shared modification is deleted:
     * the reference is replaced by a copy of the shared composite modification using the referenced infos.
     * Other modifications are left untouched.
     */
    private static JsonNode unshareMissingSharedModifications(JsonNode modification, Set<UUID> existingSharedModificationUuids) {
        UUID sharedModificationUuid = getReferencedSharedModification(modification);
        if (sharedModificationUuid != null && !existingSharedModificationUuids.contains(sharedModificationUuid)) {
            // a shared modification never holds a modification reference: its content is not walked
            return modification.path(REFERENCED_INFOS);
        }
        if (modification.path(MODIFICATIONS_INFOS) instanceof ArrayNode modificationsInfos) {
            for (int i = 0; i < modificationsInfos.size(); i++) {
                modificationsInfos.set(i, unshareMissingSharedModifications(modificationsInfos.get(i), existingSharedModificationUuids));
            }
        }
        return modification;
    }

    private void importLoadFlowParameters(Path modificationsDir, Map<UUID, UUID> oldUuidsToNewUuids) {
        List<ExportedElementInfos> loadFlowParameters = readExportedElements(modificationsDir.resolve(LOAD_FLOW_PARAMETERS_FILE));
        for (ExportedElementInfos parameters : loadFlowParameters) {
            UUID newParametersUuid = parametersRestService.createParameters(parameters.content().toString(), ParametersType.LOADFLOW_PARAMETERS);
            oldUuidsToNewUuids.put(parameters.uuid(), newParametersUuid);
        }
    }

    private void importModificationsGroups(Path modificationsDir, Map<UUID, UUID> oldGroupUuidsToNewGroupUuids, Map<UUID, UUID> oldUuidsToNewUuids,
                                           Set<UUID> existingSharedModificationUuids) throws IOException {
        for (Map.Entry<UUID, UUID> group : oldGroupUuidsToNewGroupUuids.entrySet()) {
            Path file = modificationsDir.resolve(group.getKey() + JSON);
            if (Files.exists(file)) {
                String modifications = replaceWithNewUuids(Files.readString(file), oldUuidsToNewUuids);
                for (JsonNode modification : objectMapper.readTree(modifications)) {
                    networkModificationRestService.createModification(group.getValue(), unshareMissingSharedModifications(modification, existingSharedModificationUuids));
                }
            }
        }
    }

    private void importSpreadsheetConfigCollection(Path spreadsheetsDir, UUID studyUuid, Map<UUID, UUID> oldUuidsToNewUuids, UUID parentDirectoryUuid, String description) throws IOException {
        Path file = spreadsheetsDir.resolve(SPREADSHEET_CONFIG_COLLECTION_FILE);
        if (!Files.exists(file)) {
            return;
        }
        String spreadsheetConfigCollection = replaceWithNewUuids(Files.readString(file), oldUuidsToNewUuids);
        studyRestService.setSpreadsheetConfigCollection(studyUuid, spreadsheetConfigCollection);
        UUID newCollectionUuid = spreadsheetConfigCollectionRestService.createSpreadsheetConfigCollection(spreadsheetConfigCollection);
        ElementAttributes collectionElementAttributes = new ElementAttributes(newCollectionUuid, SPREADSHEET_CONFIG_COLLECTION_ELEMENT_NAME, SPREADSHEET_CONFIG_COLLECTION.name(), 0L, description);
        exploreService.createDirectoryElementWithNewNameOrDeleteElement(collectionElementAttributes, parentDirectoryUuid, spreadsheetConfigCollectionService::delete);
    }
}
