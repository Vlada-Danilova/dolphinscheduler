/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.dolphinscheduler.api.openapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * Checks docs/openapi/resource-file-api.yaml, the OpenAPI specification of six file operations of
 * ResourcesController, against the code: the multipart upload and update bodies declared in
 * {@code @Operation(requestBody)}, the binary download with its Content-Disposition header, the query
 * parameters, the {@code Result} wrapper, the RESOURCES_TAG tag and the {@code token} header of
 * SwaggerConfiguration.
 */
class ResourceFileApiSpecTest {

    private static final String SPEC = "docs/openapi/resource-file-api.yaml";

    // server.servlet.context-path in dolphinscheduler-api/src/main/resources/application.yaml
    private static final String CONTEXT_PATH = "/dolphinscheduler";

    private static final String UPLOAD = "POST /resources";
    private static final String UPDATE = "PUT /resources";
    private static final String DELETE = "DELETE /resources";
    private static final String CREATE_DIRECTORY = "POST /resources/directory";
    private static final String VIEW = "GET /resources/view";
    private static final String DOWNLOAD = "GET /resources/download";
    private static final List<String> OPERATIONS = Arrays.asList(
            UPLOAD, UPDATE, DELETE, CREATE_DIRECTORY, VIEW, DOWNLOAD);

    // The summary and the description of the @Operation of each handler.
    private static final Map<String, String[]> OPERATION_TEXTS = new LinkedHashMap<>();

    // The description of the @Parameter of each documented request parameter, by operation and name.
    private static final Map<String, Map<String, String>> PARAMETER_TEXTS = new LinkedHashMap<>();

    /*
     * springdoc 1.6.9 passes the tag name, the summaries and the descriptions through the Spring MessageSource
     * (PropertyResolverUtils.resolve). The main application.yaml sets spring.messages.basename: i18n/messages and
     * AppConfiguration.localeResolver() defaults to Locale.US, so the running server shows the texts of
     * i18n/messages_en_US.properties where a key has one. Both the literal annotation value and that English text
     * come from the code; a specification may use either, but one of them throughout. A key without an entry in
     * messages_en_US.properties (such as CREATE_FILE or RESOURCE_FULLNAME) is shown as it is written.
     */
    private static final Map<String, String> EN_US = new HashMap<>();

    static {
        OPERATION_TEXTS.put(UPLOAD, new String[]{"uploadFile", "CREATE_FILE"});
        OPERATION_TEXTS.put(UPDATE, new String[]{"updateResource", "UPDATE_RESOURCE_NOTES"});
        OPERATION_TEXTS.put(DELETE, new String[]{"deleteResource", "DELETE_RESOURCE_BY_ID_NOTES"});
        OPERATION_TEXTS.put(CREATE_DIRECTORY, new String[]{"createDirectory", "CREATE_RESOURCE_NOTES"});
        OPERATION_TEXTS.put(VIEW, new String[]{"viewResource", "VIEW_RESOURCE_BY_ID_NOTES"});
        OPERATION_TEXTS.put(DOWNLOAD, new String[]{"downloadResource", "DOWNLOAD_RESOURCE_NOTES"});

        PARAMETER_TEXTS.put(DELETE, Collections.singletonMap("fullName", "RESOURCE_FULLNAME"));
        Map<String, String> directory = new LinkedHashMap<>();
        directory.put("type", "RESOURCE_TYPE");
        directory.put("name", "RESOURCE_NAME");
        directory.put("currentDir", "RESOURCE_CURRENT_DIR");
        PARAMETER_TEXTS.put(CREATE_DIRECTORY, directory);
        Map<String, String> view = new LinkedHashMap<>();
        view.put("fullName", "RESOURCE_FULL_NAME");
        view.put("skipLineNum", "SKIP_LINE_NUM");
        view.put("limit", "LIMIT");
        PARAMETER_TEXTS.put(VIEW, view);
        PARAMETER_TEXTS.put(DOWNLOAD, Collections.singletonMap("fullName", "RESOURCE_FULLNAME"));

        EN_US.put("RESOURCES_TAG", "resource center related operation");
        EN_US.put("CREATE_RESOURCE_NOTES", "create resource");
        EN_US.put("UPDATE_RESOURCE_NOTES", "edit resource file online");
        EN_US.put("DELETE_RESOURCE_BY_ID_NOTES", "delete resource by id");
        EN_US.put("VIEW_RESOURCE_BY_ID_NOTES", "view resource by id");
        EN_US.put("DOWNLOAD_RESOURCE_NOTES", "download resource file");
        EN_US.put("RESOURCE_TYPE", "resource file type");
        EN_US.put("RESOURCE_NAME", "resource name");
        EN_US.put("RESOURCE_FULL_NAME", "resource full name");
        EN_US.put("SKIP_LINE_NUM", "skip line num");
        EN_US.put("LIMIT", "limit");
    }

    private static final String MULTIPART = "multipart/form-data";
    private static final String URL_ENCODED = "application/x-www-form-urlencoded";
    private static final List<String> FORM_MEDIA_TYPES = Arrays.asList(URL_ENCODED, MULTIPART);

    private static JsonNode spec;

    @BeforeAll
    static void loadSpec() throws IOException {
        spec = new ObjectMapper(new YAMLFactory()).readTree(findSpec().toFile());
    }

    @Test
    void isOpenApi31() {
        assertThat(spec.path("openapi").asText()).startsWith("3.1");
    }

    @Test
    void coversExactlyTheRequestedOperations() {
        // GET /resources (paging) and the other handlers of ResourcesController were not asked for.
        assertThat(operations()).containsExactlyInAnyOrderElementsOf(OPERATIONS);
    }

    @Test
    void allReferencesResolve() {
        assertReferencesResolve(spec);
    }

    @Test
    void infoComesFromSwaggerConfiguration() {
        assertThat(text(spec.path("info").path("title"))).isEqualTo("Apache DolphinScheduler Api Docs");
        assertThat(text(spec.path("info").path("description"))).isEqualTo("Apache DolphinScheduler Api Docs");
        // The version is read from the t_ds_version table at runtime, so any value is accepted.
        assertThat(spec.path("info").path("version").asText()).as("info.version").isNotBlank();
    }

    @Test
    void operationsAreServedUnderTheContextPath() {
        // server.servlet.context-path: /dolphinscheduler/. Either the server URLs end with it and the paths are
        // the controller paths, or the paths carry it and the server URLs do not.
        List<String> servers = new ArrayList<>();
        spec.path("servers").forEach(s -> servers.add(urlPath(s.path("url").asText())));
        if (contextPathInPaths()) {
            servers.forEach(p -> assertThat(p).as("server path when the paths start with " + CONTEXT_PATH).isEmpty());
        } else {
            assertThat(servers).as("servers with the context path " + CONTEXT_PATH).isNotEmpty();
            servers.forEach(p -> assertThat(p).as("path of the server URL").isEqualTo(CONTEXT_PATH));
        }
    }

    @Test
    void everyOperationRequiresTheTokenHeader() {
        // SwaggerConfiguration.openAPI(): an apiKey scheme in the header 'token', required globally; the
        // GlobalOpenApiCustomizer clears it only for the paths excluded from the login interceptor.
        String scheme = null;
        for (Map.Entry<String, JsonNode> e : entries(spec.path("components").path("securitySchemes"))) {
            JsonNode s = resolve(e.getValue());
            if ("apiKey".equals(s.path("type").asText()) && "header".equals(s.path("in").asText())
                    && "token".equals(s.path("name").asText())) {
                scheme = e.getKey();
                assertThat(text(s.path("description"))).as("description of the token scheme")
                        .isEqualTo("DolphinScheduler access token");
            }
        }
        assertThat(scheme).as("an apiKey security scheme in the header 'token'").isNotNull();
        for (String name : OPERATIONS) {
            JsonNode op = operation(name);
            JsonNode security = op.has("security") ? op.path("security") : spec.path("security");
            assertThat(security.size()).as("security requirements of " + name).isPositive();
            boolean tokenAlone = false;
            for (JsonNode requirement : security) {
                assertThat(requirement.size()).as(name + " has an empty (anonymous) security requirement").isPositive();
                if (requirement.size() == 1 && requirement.has(scheme)) {
                    tokenAlone = true;
                }
            }
            assertThat(tokenAlone).as(name + " accepts the token header on its own").isTrue();
        }
    }

    @Test
    void everyOperationHasTheResourcesTag() {
        for (String name : OPERATIONS) {
            JsonNode tags = operation(name).path("tags");
            assertThat(tags.size()).as("tags of " + name).isEqualTo(1);
            assertText("tag of " + name, tags.get(0), "RESOURCES_TAG");
        }
        if (spec.has("tags")) {
            Set<String> declared = new HashSet<>();
            spec.path("tags").forEach(t -> declared.add(t.path("name").asText()));
            assertThat(declared).as("top-level tags").contains(operation(UPLOAD).path("tags").get(0).asText());
        }
    }

    @Test
    void summariesAndDescriptionsAreTheOperationAnnotationTexts() {
        for (String[] text : texts()) {
            assertText(text[0], text[1], text[2]);
        }
    }

    @Test
    void textsAreEitherAllAsWrittenOrAllTranslated() {
        Map<String, List<String>> modes = new LinkedHashMap<>();
        for (String[] text : texts()) {
            String translation = EN_US.get(text[2]);
            if (translation == null) {
                continue;
            }
            String mode = text[2].equals(text[1]) ? "as written" : translation.equals(text[1]) ? "translated" : null;
            if (mode != null) {
                modes.computeIfAbsent(mode, m -> new ArrayList<>()).add(text[0]);
            }
        }
        assertThat(modes.keySet()).as("the i18n keys are kept in some texts and translated in others: " + modes)
                .hasSizeLessThanOrEqualTo(1);
    }

    @Test
    void parametersHaveALocationAndNoHiddenArguments() {
        for (String name : OPERATIONS) {
            for (JsonNode p : parameters(operation(name))) {
                String where = name + " parameter " + p.path("name").asText();
                assertThat(p.path("in").asText()).as("in of " + where).isIn("query", "header", "path", "cookie");
                // The login user is a @RequestAttribute(session.user) marked @Parameter(hidden = true), and the
                // HttpServletResponse of the download is not a request parameter either.
                assertThat(p.path("name").asText()).as(where)
                        .isNotIn("loginUser", "session.user", "response", "token");
                // No handler of these operations has a @RequestParam(defaultValue).
                assertThat(resolve(p.path("schema")).has("default")).as("default of " + where).isFalse();
            }
        }
    }

    @Test
    void statusCodesAreTheDefault200() {
        // No handler sets another status: @ResponseStatus(HttpStatus.OK) on delete, the default 200 elsewhere,
        // and ApiExceptionHandler answers errors with the same status.
        for (String name : OPERATIONS) {
            Set<String> success = new TreeSet<>();
            for (Map.Entry<String, JsonNode> e : entries(operation(name).path("responses"))) {
                if (e.getKey().startsWith("2")) {
                    success.add(e.getKey());
                }
            }
            assertThat(success).as("2xx responses of " + name).containsExactly("200");
        }
    }

    @Test
    void uploadIsAMultipartFormWithTheFile() {
        // @Operation(requestBody = @RequestBody(required = true, content = @Content(mediaType = MULTIPART_FORM_DATA,
        // requiredProperties = {type, name, file, currentDir}))), the @RequestParam arguments are hidden.
        JsonNode op = operation(UPLOAD);
        assertThat(parameters(op)).as("parameters of " + UPLOAD).isEmpty();
        JsonNode body = resolve(op.path("requestBody"));
        assertThat(body.path("required").asBoolean()).as("requestBody.required of " + UPLOAD).isTrue();
        assertThat(fieldNames(body.path("content"))).as("media types of the upload body").containsExactly(MULTIPART);

        JsonNode form = body.path("content").path(MULTIPART).path("schema");
        Map<String, JsonNode> props = properties(form);
        assertThat(props.keySet()).as("upload form fields")
                .containsExactlyInAnyOrder("type", "name", "file", "currentDir");
        assertThat(required(form)).as("required upload form fields")
                .containsExactlyInAnyOrder("type", "name", "file", "currentDir");
        assertResourceType(props.get("type"), "upload type");
        assertThat(types(props.get("name"))).as("upload name").contains("string");
        assertThat(types(props.get("currentDir"))).as("upload currentDir").contains("string");
        assertBinary(props.get("file"), "upload file");
        assertResult(responseSchema(op), UPLOAD);
    }

    @Test
    void updateIsAMultipartOrUrlEncodedForm() {
        // @Operation(requestBody) of updateResource: a multipart form with an optional file
        // (@RequestParam(value = "file", required = false)) and a url-encoded form without it, both requiring
        // fullName and name.
        JsonNode op = operation(UPDATE);
        assertThat(parameters(op)).as("parameters of " + UPDATE).isEmpty();
        JsonNode body = resolve(op.path("requestBody"));
        assertThat(body.path("required").asBoolean()).as("requestBody.required of " + UPDATE).isTrue();
        assertThat(fieldNames(body.path("content"))).as("media types of the update body")
                .containsExactlyInAnyOrder(MULTIPART, URL_ENCODED);

        JsonNode multipart = body.path("content").path(MULTIPART).path("schema");
        Map<String, JsonNode> props = properties(multipart);
        assertThat(props.keySet()).as("multipart update fields").containsExactlyInAnyOrder("fullName", "name", "file");
        assertThat(required(multipart)).as("required multipart update fields")
                .containsExactlyInAnyOrder("fullName", "name");
        assertThat(types(props.get("fullName"))).as("update fullName").contains("string");
        assertThat(types(props.get("name"))).as("update name").contains("string");
        assertBinary(props.get("file"), "update file");

        JsonNode urlEncoded = body.path("content").path(URL_ENCODED).path("schema");
        Map<String, JsonNode> fields = properties(urlEncoded);
        assertThat(fields.keySet()).as("url-encoded update fields").containsExactlyInAnyOrder("fullName", "name");
        assertThat(required(urlEncoded)).as("required url-encoded update fields")
                .containsExactlyInAnyOrder("fullName", "name");
        assertThat(types(fields.get("fullName"))).as("url-encoded fullName").contains("string");
        assertThat(types(fields.get("name"))).as("url-encoded name").contains("string");
        assertResult(responseSchema(op), UPDATE);
    }

    @Test
    void downloadReturnsTheFileAsAnAttachment() {
        JsonNode op = operation(DOWNLOAD);
        assertThat(parameterNames(op)).as("parameters of " + DOWNLOAD).containsExactly("fullName");
        JsonNode fullName = parameter(op, "fullName", "query");
        assertThat(fullName.path("required").asBoolean()).as("fullName is required").isTrue();
        assertThat(types(fullName.path("schema"))).as("fullName").contains("string");
        assertThat(op.has("requestBody")).as("requestBody of " + DOWNLOAD).isFalse();

        // @ApiResponse(responseCode = "200", description = "Resource file", headers = @Header(CONTENT_DISPOSITION),
        // content = @Content(APPLICATION_OCTET_STREAM, binary)); ResourcesServiceImpl.downloadResource sets the
        // content type application/octet-stream and "Content-Disposition: attachment;filename=...".
        JsonNode ok = resolve(op.path("responses").path("200"));
        assertThat(text(ok.path("description"))).as("description of the download response").isEqualTo("Resource file");
        JsonNode media = ok.path("content").path("application/octet-stream");
        assertThat(media.isObject())
                .as("application/octet-stream content of the download, in " + ok.path("content")).isTrue();
        assertBinary(media.path("schema"), "download body");
        JsonNode header = null;
        for (Map.Entry<String, JsonNode> e : entries(ok.path("headers"))) {
            if ("content-disposition".equalsIgnoreCase(e.getKey())) {
                header = resolve(e.getValue());
            }
        }
        assertThat(header).as("Content-Disposition header of the download response").isNotNull();
        assertThat(types(header.path("schema"))).as("Content-Disposition schema").contains("string");
    }

    @Test
    void createDirectoryTakesTheTypeTheNameAndTheParentDirectory() {
        JsonNode op = operation(CREATE_DIRECTORY);
        assertThat(requestFieldNames(op)).as("request fields of " + CREATE_DIRECTORY)
                .containsExactlyInAnyOrder("type", "name", "currentDir");
        for (Field f : fields(op, "type")) {
            assertThat(f.required).as(f.where + " is required").isTrue();
            assertResourceType(f.schema, f.where);
        }
        for (String name : Arrays.asList("name", "currentDir")) {
            for (Field f : fields(op, name)) {
                assertThat(f.required).as(f.where + " is required").isTrue();
                assertThat(types(f.schema)).as(f.where).contains("string");
            }
        }
        assertResult(responseSchema(op), CREATE_DIRECTORY);
    }

    @Test
    void viewTakesTheFileAndTheLineWindow() {
        JsonNode op = operation(VIEW);
        assertThat(parameterNames(op)).as("parameters of " + VIEW)
                .containsExactlyInAnyOrder("fullName", "skipLineNum", "limit");
        JsonNode fullName = parameter(op, "fullName", "query");
        assertThat(fullName.path("required").asBoolean()).as("fullName is required").isTrue();
        assertThat(types(fullName.path("schema"))).as("fullName").contains("string");
        // int skipLineNum and int limit
        for (String name : Arrays.asList("skipLineNum", "limit")) {
            JsonNode p = parameter(op, name, "query");
            assertThat(p.path("required").asBoolean()).as(name + " is required").isTrue();
            assertThat(types(p.path("schema"))).as(name).contains("integer");
            assertThat(resolve(p.path("schema")).path("format").asText()).as("format of " + name).isEqualTo("int32");
        }
        // Result<FetchFileContentResponse>
        assertResult(responseSchema(op), VIEW);
        JsonNode data = properties(responseSchema(op)).get("data");
        assertThat(properties(data).keySet()).as("FetchFileContentResponse properties").containsExactly("content");
        assertThat(types(properties(data).get("content"))).as("FetchFileContentResponse.content").contains("string");
    }

    @Test
    void deleteTakesTheFullName() {
        JsonNode op = operation(DELETE);
        assertThat(requestFieldNames(op)).as("request fields of " + DELETE).containsExactly("fullName");
        for (Field f : fields(op, "fullName")) {
            assertThat(f.required).as(f.where + " is required").isTrue();
            assertThat(types(f.schema)).as(f.where).contains("string");
        }
        assertResult(responseSchema(op), DELETE);
    }

    // ---- code facts ----

    /** ResourceType of dolphinscheduler-spi: FILE and ALL, serialized by name. */
    private static void assertResourceType(JsonNode schema, String where) {
        assertThat(types(schema)).as(where).contains("string");
        assertThat(enumOf(schema)).as("enum of " + where).containsExactlyInAnyOrder("FILE", "ALL");
    }

    /** A file part: a binary string (3.0 style format: binary, or the 3.1 contentMediaType), never base64. */
    private static void assertBinary(JsonNode schema, String where) {
        JsonNode resolved = resolve(schema);
        assertThat(types(resolved)).as(where).contains("string");
        boolean binary = "binary".equals(resolved.path("format").asText())
                || !resolved.path("contentMediaType").asText().isEmpty();
        assertThat(binary).as(where + " is binary (format: binary or contentMediaType): " + resolved).isTrue();
        assertThat(resolved.has("contentEncoding")).as("contentEncoding of " + where).isFalse();
    }

    /**
     * Result of api.utils: the Lombok @Data fields code, msg and data, and the boolean getters isSuccess() and
     * isFailed(), which Jackson writes as success and failed.
     */
    private static void assertResult(JsonNode schema, String where) {
        Map<String, JsonNode> props = properties(schema);
        assertThat(props).as("Result returned by " + where).containsKeys("code", "msg", "data", "success", "failed");
        assertThat(types(props.get("code"))).as("Result.code").contains("integer");
        assertThat(props.get("code").path("format").asText()).as("format of Result.code (Integer)").isEqualTo("int32");
        assertThat(types(props.get("msg"))).as("Result.msg").contains("string");
        assertThat(types(props.get("success"))).as("Result.success").contains("boolean");
        assertThat(types(props.get("failed"))).as("Result.failed").contains("boolean");
    }

    /** {where, actual text or null, i18n key} of each text that the annotations fix. */
    private static List<String[]> texts() {
        List<String[]> result = new ArrayList<>();
        for (Map.Entry<String, String[]> e : OPERATION_TEXTS.entrySet()) {
            JsonNode op = operation(e.getKey());
            result.add(new String[]{"summary of " + e.getKey(), textOrNull(op.path("summary")), e.getValue()[0]});
            result.add(new String[]{"description of " + e.getKey(), textOrNull(op.path("description")),
                    e.getValue()[1]});
            if (op.path("tags").size() > 0) {
                result.add(new String[]{"tag of " + e.getKey(), textOrNull(op.path("tags").get(0)), "RESOURCES_TAG"});
            }
        }
        for (Map.Entry<String, Map<String, String>> e : PARAMETER_TEXTS.entrySet()) {
            JsonNode op = operation(e.getKey());
            for (Map.Entry<String, String> p : e.getValue().entrySet()) {
                for (Field f : fields(op, p.getKey())) {
                    result.add(new String[]{"description of " + e.getKey() + " " + f.where,
                            textOrNull(f.description), p.getValue()});
                }
            }
        }
        return result;
    }

    private static void assertText(String where, JsonNode node, String key) {
        assertText(where, textOrNull(node), key);
    }

    private static void assertText(String where, String actual, String key) {
        assertThat(actual).as(where).isNotNull();
        if (EN_US.containsKey(key)) {
            assertThat(actual).as(where + ": the annotation text or its i18n/messages_en_US.properties entry")
                    .isIn(key, EN_US.get(key));
        } else {
            assertThat(actual).as(where + ": the annotation text (it has no i18n entry)").isEqualTo(key);
        }
    }

    /** A request field: a query parameter or a property of a form body. */
    private static final class Field {

        final String where;
        final JsonNode schema;
        final boolean required;
        final JsonNode description;

        Field(String where, JsonNode schema, boolean required, JsonNode description) {
            this.where = where;
            this.schema = schema;
            this.required = required;
            this.description = description;
        }
    }

    /**
     * The places of a @RequestParam of a handler without consumes. Spring reads it from the query string or from a
     * form body (the servlet container parses a POST form, Spring's FormContentFilter a PUT or DELETE form), so a
     * query parameter and a url-encoded or multipart form field are both correct; it must not be in both.
     */
    private static List<Field> fields(JsonNode op, String name) {
        List<Field> result = new ArrayList<>();
        for (JsonNode p : parameters(op)) {
            if (name.equals(p.path("name").asText()) && "query".equals(p.path("in").asText())) {
                result.add(new Field("query parameter " + name, p.path("schema"), p.path("required").asBoolean(),
                        p.path("description")));
            }
        }
        boolean query = !result.isEmpty();
        JsonNode body = resolve(op.path("requestBody"));
        for (String mediaType : FORM_MEDIA_TYPES) {
            JsonNode schema = body.path("content").path(mediaType).path("schema");
            JsonNode property = properties(schema).get(name);
            if (property != null) {
                assertThat(query).as(name + " is both a query parameter and a " + mediaType + " field").isFalse();
                assertThat(body.path("required").asBoolean())
                        .as("requestBody.required of the form with " + name).isTrue();
                result.add(new Field(mediaType + " field " + name, property, required(schema).contains(name),
                        property.path("description")));
            }
        }
        assertThat(result).as("request field " + name + " (query parameter or form field)").isNotEmpty();
        return result;
    }

    /** The names of the parameters and of the form body fields of an operation. */
    private static Set<String> requestFieldNames(JsonNode op) {
        Set<String> result = new TreeSet<>(parameterNames(op));
        JsonNode content = resolve(op.path("requestBody")).path("content");
        for (String mediaType : fieldNames(content)) {
            assertThat(FORM_MEDIA_TYPES).as("media type of the request body of " + op.path("operationId").asText())
                    .contains(mediaType);
            result.addAll(properties(content.path(mediaType).path("schema")).keySet());
        }
        return result;
    }

    // ---- OpenAPI document helpers ----

    private static final Set<String> HTTP_METHODS = new HashSet<>(
            Arrays.asList("get", "put", "post", "delete", "patch", "head", "options", "trace"));

    private static Path findSpec() {
        for (Path dir = Paths.get("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve(SPEC);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return fail("The specification file " + SPEC + " was not found in the project root");
    }

    private static List<Map.Entry<String, JsonNode>> entries(JsonNode node) {
        List<Map.Entry<String, JsonNode>> result = new ArrayList<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext();) {
            result.add(it.next());
        }
        return result;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, JsonNode> e : entries(node)) {
            result.add(e.getKey());
        }
        return result;
    }

    private static boolean contextPathInPaths() {
        List<String> paths = fieldNames(spec.path("paths"));
        if (paths.isEmpty()) {
            return false;
        }
        for (String path : paths) {
            if (!path.startsWith(CONTEXT_PATH + "/")) {
                return false;
            }
        }
        return true;
    }

    /** The path of a server URL, absolute or relative, without a trailing slash. */
    private static String urlPath(String url) {
        String rest = url;
        int scheme = rest.indexOf("://");
        if (scheme >= 0) {
            rest = rest.substring(scheme + 3);
            int slash = rest.indexOf('/');
            rest = slash < 0 ? "" : rest.substring(slash);
        }
        while (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        return rest;
    }

    /** A path of the specification as a controller path: path variables as {}, the context path removed. */
    private static String normalizePath(String path) {
        String result = path.replaceAll("\\{[^}]*}", "{}");
        if (contextPathInPaths()) {
            result = result.substring(CONTEXT_PATH.length());
        }
        return result;
    }

    /** "METHOD /path" of every operation. */
    private static Set<String> operations() {
        Set<String> result = new TreeSet<>();
        for (Map.Entry<String, JsonNode> path : entries(spec.path("paths"))) {
            for (Map.Entry<String, JsonNode> op : entries(resolve(path.getValue()))) {
                if (HTTP_METHODS.contains(op.getKey())) {
                    result.add(op.getKey().toUpperCase() + " " + normalizePath(path.getKey()));
                }
            }
        }
        return result;
    }

    private static JsonNode pathItem(String path) {
        for (Map.Entry<String, JsonNode> entry : entries(spec.path("paths"))) {
            if (normalizePath(entry.getKey()).equals(path)) {
                return resolve(entry.getValue());
            }
        }
        return fail("No path " + path + " in the specification");
    }

    /** The operation "METHOD /path". */
    private static JsonNode operation(String name) {
        String[] parts = name.split(" ", 2);
        JsonNode op = pathItem(parts[1]).path(parts[0].toLowerCase());
        assertThat(op.isObject()).as(name + " is in the specification").isTrue();
        return op;
    }

    /** The parameters of the operation and of its path item, with $ref resolved. */
    private static List<JsonNode> parameters(JsonNode op) {
        List<JsonNode> result = new ArrayList<>();
        op.path("parameters").forEach(p -> result.add(resolve(p)));
        for (Map.Entry<String, JsonNode> path : entries(spec.path("paths"))) {
            JsonNode item = resolve(path.getValue());
            for (Map.Entry<String, JsonNode> e : entries(item)) {
                if (e.getValue() == op) {
                    for (JsonNode p : item.path("parameters")) {
                        JsonNode resolved = resolve(p);
                        boolean overridden = false;
                        for (JsonNode r : result) {
                            overridden |= r.path("name").equals(resolved.path("name"))
                                    && r.path("in").equals(resolved.path("in"));
                        }
                        if (!overridden) {
                            result.add(resolved);
                        }
                    }
                }
            }
        }
        return result;
    }

    private static Set<String> parameterNames(JsonNode op) {
        Set<String> names = new TreeSet<>();
        parameters(op).forEach(p -> names.add(p.path("name").asText()));
        return names;
    }

    private static JsonNode parameter(JsonNode op, String name, String in) {
        for (JsonNode p : parameters(op)) {
            if (name.equals(p.path("name").asText()) && in.equals(p.path("in").asText())) {
                return p;
            }
        }
        return fail("No " + in + " parameter " + name + " in " + op.path("operationId").asText());
    }

    /** The schema of the 200 response: of application/json, else of the wildcard media type, else of the only one. */
    private static JsonNode responseSchema(JsonNode op) {
        JsonNode response = resolve(op.path("responses").path("200"));
        assertThat(response.isObject()).as("200 response of " + op.path("operationId").asText()).isTrue();
        JsonNode content = response.path("content");
        JsonNode media = content.path("application/json");
        if (media.isMissingNode()) {
            media = content.path("*/*");
        }
        if (media.isMissingNode() && content.size() == 1) {
            media = content.elements().next();
        }
        assertThat(media.path("schema").isObject()).as("JSON schema of the 200 response in " + content).isTrue();
        return media.path("schema");
    }

    private static JsonNode resolve(JsonNode node) {
        int depth = 0;
        while (node != null && node.has("$ref")) {
            String ref = node.get("$ref").asText();
            assertThat(ref).as("local reference").startsWith("#/");
            node = spec.at(ref.substring(1));
            assertThat(node.isMissingNode()).as("target of " + ref).isFalse();
            assertThat(++depth).as("reference chain of " + ref).isLessThan(20);
        }
        return unwrapNullable(node);
    }

    /** An OpenAPI 3.1 nullable wrapper, oneOf or anyOf of one schema and {type: 'null'}, is that schema. */
    private static JsonNode unwrapNullable(JsonNode node) {
        for (String composition : Arrays.asList("oneOf", "anyOf")) {
            JsonNode parts = node.path(composition);
            if (parts.isArray() && parts.size() == 2) {
                for (int i = 0; i < 2; i++) {
                    if ("null".equals(parts.get(1 - i).path("type").asText())
                            && !"null".equals(parts.get(i).path("type").asText())) {
                        return resolve(parts.get(i));
                    }
                }
            }
        }
        return node;
    }

    /** The properties of a schema, merged over allOf, with each property schema resolved. */
    private static Map<String, JsonNode> properties(JsonNode schema) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        JsonNode resolved = resolve(schema);
        resolved.path("allOf").forEach(part -> result.putAll(properties(part)));
        for (Map.Entry<String, JsonNode> e : entries(resolved.path("properties"))) {
            result.put(e.getKey(), resolve(e.getValue()));
        }
        return result;
    }

    /** The required properties of a schema, merged over allOf. */
    private static Set<String> required(JsonNode schema) {
        JsonNode resolved = resolve(schema);
        Set<String> result = new LinkedHashSet<>();
        resolved.path("required").forEach(r -> result.add(r.asText()));
        resolved.path("allOf").forEach(part -> result.addAll(required(part)));
        return result;
    }

    /** The types of a schema: OpenAPI 3.1 allows a list, such as [string, "null"]. */
    private static Set<String> types(JsonNode schema) {
        JsonNode resolved = resolve(schema);
        Set<String> result = new HashSet<>();
        JsonNode type = resolved.path("type");
        if (type.isArray()) {
            type.forEach(t -> result.add(t.asText()));
        } else if (type.isTextual()) {
            result.add(type.asText());
        }
        resolved.path("allOf").forEach(part -> result.addAll(types(part)));
        return result;
    }

    private static List<String> enumOf(JsonNode schema) {
        JsonNode resolved = resolve(schema);
        List<String> result = new ArrayList<>();
        resolved.path("enum").forEach(v -> {
            if (!v.isNull()) {
                result.add(v.asText());
            }
        });
        if (result.isEmpty()) {
            resolved.path("allOf").forEach(part -> result.addAll(enumOf(part)));
        }
        return result;
    }

    private static void assertReferencesResolve(JsonNode node) {
        if (node.isObject()) {
            if (node.has("$ref") && node.get("$ref").isTextual()) {
                resolve(node);
            }
            node.forEach(ResourceFileApiSpecTest::assertReferencesResolve);
        } else if (node.isArray()) {
            node.forEach(ResourceFileApiSpecTest::assertReferencesResolve);
        }
    }

    private static String textOrNull(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? null : text(node);
    }

    private static String text(JsonNode node) {
        return normalize(node.asText());
    }

    /** Line breaks and runs of spaces depend on the YAML style, so the texts are compared without them. */
    private static String normalize(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }
}
