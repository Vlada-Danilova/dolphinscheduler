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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * Checks docs/openapi/datasource-api.yaml, the OpenAPI specification of nine data source operations of
 * DataSourceController (create, update, query by id, the list by type, the paging query, the connection check of a
 * request, the connection test of a saved data source, delete and the name check), against the code.
 */
class DataSourceApiSpecTest {

    private static final String SPEC = "docs/openapi/datasource-api.yaml";

    // server.servlet.context-path in dolphinscheduler-api/src/main/resources/application.yaml.
    private static final String CONTEXT_PATH = "/dolphinscheduler";

    private static final String DATASOURCES = "/datasources";
    private static final String BY_ID = DATASOURCES + "/{}";
    private static final String LIST = DATASOURCES + "/list";
    private static final String CONNECT = DATASOURCES + "/connect";
    private static final String CONNECT_TEST = DATASOURCES + "/{}/connect-test";
    private static final String VERIFY_NAME = DATASOURCES + "/verify-name";

    // The constants of org.apache.dolphinscheduler.spi.enums.DbType. It has no @JsonValue and Spring binds a request
    // parameter to an enum by its name, so the names are the values on the wire.
    private static final List<String> DB_TYPE = Arrays.asList("MYSQL", "POSTGRESQL", "HIVE", "SPARK", "CLICKHOUSE",
            "ORACLE", "SQLSERVER", "DB2", "PRESTO", "H2", "REDSHIFT", "ATHENA", "TRINO", "STARROCKS", "AZURESQL", "DAMENG",
            "OCEANBASE", "SSH", "KYUUBI", "DATABEND", "SNOWFLAKE", "VERTICA", "HANA", "DORIS", "ZEPPELIN", "SAGEMAKER",
            "K8S", "ALIYUN_SERVERLESS_SPARK", "DOLPHINDB");

    // DataSourceController.DATA_SOURCE_BODY_DESCRIPTION, a literal text and not an i18n key.
    private static final String BODY_DESCRIPTION =
            "The type field selects the data source plugin. Include plugin-specific fields at the top level.";

    /**
     * The texts of @Tag, @Operation(description) and @Parameter(description) are i18n keys. springdoc 1.6.9
     * resolves them through the application MessageSource (PropertyResolverUtils.resolve), and the API server
     * configures spring.messages.basename=i18n/messages with Locale.US as the default locale (AppConfiguration).
     * Without that MessageSource, or with springdoc.disable-i18n, the keys stay as they are. Both readings are
     * correct for the code, so each text may be the key or its messages_en_US.properties value, nothing else, with
     * one choice for the whole file. A key without an en_US entry stays the key in both readings.
     */
    private static final Map<String, String> EN_US = new HashMap<>();

    static {
        EN_US.put("DATA_SOURCE_TAG", "data source related operation");
        EN_US.put("CREATE_DATA_SOURCE_NOTES", "create data source");
        EN_US.put("UPDATE_DATA_SOURCE_NOTES", "update data source");
        EN_US.put("QUERY_DATA_SOURCE_NOTES", "query data source by id");
        EN_US.put("QUERY_DATA_SOURCE_LIST_BY_TYPE_NOTES", "query data source list by database type");
        EN_US.put("QUERY_DATA_SOURCE_LIST_PAGING_NOTES", "query data source list paging");
        EN_US.put("CONNECT_DATA_SOURCE_NOTES", "CONNECT DATA SOURCE");
        EN_US.put("CONNECT_DATA_SOURCE_TEST_NOTES", "connect data source test");
        EN_US.put("DELETE_DATA_SOURCE_NOTES", "delete data source");
        EN_US.put("VERIFY_DATA_SOURCE_NOTES", "verify data source");
        EN_US.put("DATA_SOURCE_ID", "DATA SOURCE ID");
        EN_US.put("DB_TYPE", "database type");
        EN_US.put("DATA_SOURCE_NAME", "data source name");
        EN_US.put("SEARCH_VAL", "search val");
        EN_US.put("PAGE_NO", "page no");
        EN_US.put("PAGE_SIZE", "page size");
    }

    /** The operations under a path that AppConfiguration excludes from the login interceptor. */
    private static final List<String> PUBLIC_OPERATIONS = Collections.<String>emptyList();

    /** The operations that read a @RequestBody String and declare its JSON schema in @Operation(requestBody). */
    private static final List<String> JSON_BODY_OPERATIONS = Arrays.asList("POST " + DATASOURCES, "PUT " + BY_ID, "POST " + CONNECT);

    private static final List<String> FORM_MEDIA_TYPES = Arrays.asList("application/x-www-form-urlencoded", "multipart/form-data");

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
    void allReferencesResolve() {
        assertReferencesResolve(spec);
    }

    @Test
    void infoComesFromSwaggerConfiguration() {
        assertThat(text(spec.path("info").path("title"))).as("info.title of SwaggerConfiguration.openAPI()")
                .isEqualTo("Apache DolphinScheduler Api Docs");
        assertThat(text(spec.path("info").path("description"))).as("info.description of SwaggerConfiguration.openAPI()")
                .isEqualTo("Apache DolphinScheduler Api Docs");
    }

    @Test
    void urlsIncludeTheServletContextPath() {
        // The API server is mounted under server.servlet.context-path: /dolphinscheduler/. Either every server URL
        // ends with it, or the paths themselves start with it.
        boolean prefixedPaths = true;
        for (String path : fieldNames(spec.path("paths"))) {
            prefixedPaths &= path.startsWith(CONTEXT_PATH + "/");
        }
        if (prefixedPaths) {
            return;
        }
        JsonNode servers = spec.path("servers");
        assertThat(servers.size()).as("servers with the context path " + CONTEXT_PATH + " (the paths do not have it)")
                .isGreaterThan(0);
        for (JsonNode server : servers) {
            assertThat(urlPath(server.path("url").asText())).as("path of the server URL " + server.path("url").asText())
                    .isEqualTo(CONTEXT_PATH);
        }
    }

    @Test
    void everyOperationHasTheControllerTag() {
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            JsonNode tags = op.getValue().path("tags");
            assertThat(tags.size()).as("tags of " + op.getKey()).isEqualTo(1);
            assertThat(i18n(tags.get(0))).as("@Tag(name = \"DATA_SOURCE_TAG\") on " + op.getKey()).isEqualTo("DATA_SOURCE_TAG");
        }
    }

    @Test
    void textsAreEitherAllMessageKeysOrAllEnglishMessages() {
        // One reading for the whole file: the springdoc output without the MessageSource (keys) or with it (en_US).
        // A key without a messages_en_US.properties entry is the same in both readings and decides nothing.
        Map<String, String> literal = new TreeMap<>();
        Map<String, String> translated = new TreeMap<>();
        for (JsonNode tag : spec.path("tags")) {
            classify(tag.path("name"), "top-level tag", literal, translated);
        }
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            for (JsonNode tag : op.getValue().path("tags")) {
                classify(tag, "tag of " + op.getKey(), literal, translated);
            }
            classify(op.getValue().path("description"), "description of " + op.getKey(), literal, translated);
            for (JsonNode p : parameters(op.getValue())) {
                classify(p.path("description"), "description of parameter " + p.path("name").asText() + " of " + op.getKey(), literal, translated);
            }
            for (Input input : inputs(op.getValue()).values()) {
                if (!"form".equals(input.location)) {
                    continue;
                }
                classify(input.description, "description of " + input.name + " of " + op.getKey(), literal, translated);
            }
        }
        assertThat(literal.isEmpty() || translated.isEmpty())
                .as("the texts mix " + literal.size() + " message keys, such as " + sample(literal) + ", with "
                        + translated.size() + " English messages, such as " + sample(translated))
                .isTrue();
    }

    private static String sample(Map<String, String> texts) {
        StringBuilder result = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, String> e : texts.entrySet()) {
            if (count++ == 3) {
                return result.append(", ...").toString();
            }
            result.append(count > 1 ? ", " : "").append(e.getKey()).append(" = '").append(e.getValue()).append("'");
        }
        return result.toString();
    }

    private static void classify(JsonNode node, String where, Map<String, String> literal, Map<String, String> translated) {
        String text = text(node);
        if (EN_US.containsKey(text)) {
            literal.put(where, text);
        } else if (EN_US.containsValue(text)) {
            translated.put(where, text);
        }
    }

    @Test
    void everyParameterHasALocationAndThePathParametersMatchThePath() {
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            Set<String> expected = new HashSet<>();
            Matcher matcher = Pattern.compile("\\{([^}]+)}").matcher(op.getKey().substring(op.getKey().indexOf(' ') + 1));
            while (matcher.find()) {
                expected.add(matcher.group(1));
            }
            Set<String> actual = new HashSet<>();
            for (JsonNode p : parameters(op.getValue())) {
                String in = p.path("in").asText();
                assertThat(in).as("'in' of parameter " + p.path("name").asText() + " of " + op.getKey())
                        .isIn("path", "query", "header", "cookie");
                if ("path".equals(in)) {
                    assertThat(p.path("required").asBoolean()).as("path parameter " + p.path("name").asText() + " of " + op.getKey() + " is required")
                            .isTrue();
                    actual.add(p.path("name").asText());
                }
            }
            assertThat(actual).as("path parameters of " + op.getKey()).isEqualTo(expected);
        }
    }

    @Test
    void theLoginUserIsNotARequestParameter() {
        // @RequestAttribute(SESSION_USER) User loginUser is set by LoginHandlerInterceptor, not sent by the client.
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            for (JsonNode p : parameters(op.getValue())) {
                assertThat(p.path("name").asText()).as("parameter of " + op.getKey()).isNotIn("loginUser", "SESSION_USER", "session.user");
            }
            assertThat(inputs(op.getValue()).keySet()).as("request parameters of " + op.getKey()).doesNotContain("loginUser");
        }
    }

    @Test
    void operationsRequireTheTokenHeader() {
        // SwaggerConfiguration declares the apiKey scheme 'token' in the header 'token' as the global requirement and
        // clears it only for the paths that AppConfiguration excludes from the login interceptor.
        for (Map.Entry<String, JsonNode> op : normalizedOperations().entrySet()) {
            if (PUBLIC_OPERATIONS.contains(op.getKey())) {
                continue;
            }
            JsonNode security = op.getValue().has("security") ? op.getValue().path("security") : spec.path("security");
            assertThat(security.size()).as("security requirements of " + op.getKey()).isGreaterThan(0);
            boolean token = false;
            for (JsonNode requirement : security) {
                for (String scheme : fieldNames(requirement)) {
                    JsonNode s = resolve(spec.path("components").path("securitySchemes").path(scheme));
                    token |= "apiKey".equals(s.path("type").asText()) && "header".equals(s.path("in").asText())
                            && "token".equals(s.path("name").asText());
                }
            }
            assertThat(token).as(op.getKey() + " requires an apiKey scheme in the header 'token'").isTrue();
        }
    }

    @Test
    void coversExactlyTheNineDataSourceOperations() {
        assertThat(operations()).containsExactlyInAnyOrder(
                "POST " + DATASOURCES,
                "GET " + DATASOURCES,
                "GET " + BY_ID,
                "PUT " + BY_ID,
                "DELETE " + BY_ID,
                "GET " + LIST,
                "POST " + CONNECT,
                "GET " + CONNECT_TEST,
                "GET " + VERIFY_NAME);
    }

    @Test
    void summariesAndDescriptionsAreTheOperationAnnotationTexts() {
        assertTexts("POST " + DATASOURCES, "createDataSource", "CREATE_DATA_SOURCE_NOTES");
        assertTexts("PUT " + BY_ID, "updateDataSource", "UPDATE_DATA_SOURCE_NOTES");
        assertTexts("GET " + BY_ID, "queryDataSource", "QUERY_DATA_SOURCE_NOTES");
        assertTexts("GET " + LIST, "queryDataSourceList", "QUERY_DATA_SOURCE_LIST_BY_TYPE_NOTES");
        assertTexts("GET " + DATASOURCES, "queryDataSourceListPaging", "QUERY_DATA_SOURCE_LIST_PAGING_NOTES");
        assertTexts("POST " + CONNECT, "connectDataSource", "CONNECT_DATA_SOURCE_NOTES");
        assertTexts("GET " + CONNECT_TEST, "connectionTest", "CONNECT_DATA_SOURCE_TEST_NOTES");
        assertTexts("DELETE " + BY_ID, "deleteDataSource", "DELETE_DATA_SOURCE_NOTES");
        assertTexts("GET " + VERIFY_NAME, "verifyDataSourceName", "VERIFY_DATA_SOURCE_NOTES");
    }

    @Test
    void theDataSourceIdIsARequiredInt32PathParameter() {
        // @PathVariable Integer id (update) and int id (the others), with @Parameter(description = "DATA_SOURCE_ID").
        for (String key : Arrays.asList("GET " + BY_ID, "PUT " + BY_ID, "DELETE " + BY_ID, "GET " + CONNECT_TEST)) {
            JsonNode id = pathParameterAt(key, operation(key), 0);
            assertInteger(id.path("schema"), "int32", "id of " + key);
            assertThat(i18n(id.path("description"))).as("description of the id of " + key).isEqualTo("DATA_SOURCE_ID");
        }
    }

    @Test
    void createUpdateAndConnectTakeTheDataSourceRequestAsAJsonBody() {
        // @RequestBody String jsonStr, declared by @Operation(requestBody = @RequestBody(required = true,
        // content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/DataSourceRequest")))).
        // SwaggerConfiguration builds DataSourceRequest from BaseDataSourceParamDTO, requires 'type' and allows the
        // fields of each plugin as additional properties.
        for (String key : JSON_BODY_OPERATIONS) {
            JsonNode body = resolve(operation(key).path("requestBody"));
            assertThat(body.isObject()).as("request body of " + key).isTrue();
            assertThat(body.path("required").asBoolean(false)).as("the request body of " + key + " is required").isTrue();
            assertThat(fieldNames(body.path("content"))).as("media types of the request body of " + key).containsExactly("application/json");
            assertThat(text(body.path("description"))).as("description of the request body of " + key).isEqualTo(BODY_DESCRIPTION);
            JsonNode schema = body.path("content").path("application/json").path("schema");
            Map<String, JsonNode> props = assertObject(schema, "the DataSourceRequest of " + key,
                    "id", "name", "note", "host", "port", "database", "userName", "password", "other", "type");
            assertIntegers(schema, "DataSourceRequest", "int32", "id", "port");
            assertStrings(schema, "DataSourceRequest", "name", "note", "host", "database", "userName", "password");
            assertEnum(schema, "DataSourceRequest", "type", DB_TYPE);
            assertThat(types(props.get("other"))).as("DataSourceRequest.other (Map<String, String>)").contains("object");
            assertThat(types(attribute(props.get("other"), "additionalProperties"))).as("values of DataSourceRequest.other").contains("string");
            assertThat(required(schema)).as("required properties of the DataSourceRequest of " + key).containsExactly("type");
            JsonNode additional = attribute(schema, "additionalProperties");
            assertThat(additional.isBoolean() && !additional.asBoolean()).as("the DataSourceRequest of " + key + " allows the plugin fields").isFalse();
            assertThat(inputs(operation(key))).as("request parameters of " + key).isEmpty();
        }
    }

    @Test
    void theListByTypeTakesTheDatabaseType() {
        String key = "GET " + LIST;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key).containsExactly("type");
        // @RequestParam("type") DbType type: required, no default.
        expect(key, "type").required().enumOf(DB_TYPE).noDefault().description("DB_TYPE");
    }

    @Test
    void pagingQueryTakesTheFilterAndThePage() {
        String key = "GET " + DATASOURCES;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key)
                .containsExactlyInAnyOrder("searchVal", "pageNo", "pageSize");
        expect(key, "searchVal").optional().string().noDefault().description("SEARCH_VAL");
        expect(key, "pageNo").required().integer("int32").noDefault().description("PAGE_NO");
        expect(key, "pageSize").required().integer("int32").noDefault().description("PAGE_SIZE");
    }

    @Test
    void theNameCheckTakesTheName() {
        String key = "GET " + VERIFY_NAME;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key).containsExactly("name");
        expect(key, "name").required().string().noDefault().description("DATA_SOURCE_NAME");
    }

    @Test
    void theOtherOperationsTakeOnlyThePathVariables() {
        for (String key : Arrays.asList("GET " + BY_ID, "DELETE " + BY_ID, "GET " + CONNECT_TEST)) {
            assertThat(inputs(operation(key))).as("request parameters of " + key).isEmpty();
            assertThat(operation(key).has("requestBody")).as(key + " has no request body").isFalse();
        }
    }

    @Test
    void successStatusesFollowResponseStatus() {
        // @ResponseStatus(HttpStatus.CREATED) on createDataSource only; connectDataSource is a POST that answers 200.
        assertThat(successStatuses("POST " + DATASOURCES)).as("2xx responses of POST " + DATASOURCES).containsExactly("201");
        for (String key : operations()) {
            if (!key.equals("POST " + DATASOURCES)) {
                assertThat(successStatuses(key)).as("2xx responses of " + key).containsExactly("200");
            }
        }
    }

    @Test
    void createAndUpdateReturnTheDataSource() {
        // Result<DataSource>.
        for (String key : Arrays.asList("POST " + DATASOURCES, "PUT " + BY_ID)) {
            assertDataSource(dataOf(key), "data of " + key);
        }
    }

    @Test
    void theListsReturnDataSources() {
        // Result<Object>: queryDataSourceList puts a List<DataSource> into it, queryDataSourceListPaging a
        // PageInfo<DataSource>.
        assertArray(dataOf("GET " + LIST), "data of GET " + LIST, items -> assertDataSource(items, "items of the data of GET " + LIST));
        assertPageInfo(dataOf("GET " + DATASOURCES), "data of GET " + DATASOURCES, items -> assertDataSource(items, "PageInfo.totalList items"));
    }

    @Test
    void queryByIdReturnsTheParametersOfTheDataSource() {
        // Result<Object>: queryDataSource puts the BaseDataSourceParamDTO of the plugin into it, the shape of the
        // request body, with the plugin fields at the top level.
        JsonNode data = dataOf("GET " + BY_ID);
        Map<String, JsonNode> props = properties(data);
        assertThat(props.keySet()).as("properties of the data of GET " + BY_ID)
                .contains("id", "name", "note", "host", "port", "database", "userName", "password", "other", "type");
        assertEnum(data, "data of GET " + BY_ID, "type", DB_TYPE);
    }

    @Test
    void theChecksAndDeleteReturnABoolean() {
        // Result<Boolean>, with Boolean.TRUE when the check or the delete succeeds.
        for (String key : Arrays.asList("POST " + CONNECT, "GET " + CONNECT_TEST, "DELETE " + BY_ID, "GET " + VERIFY_NAME)) {
            assertThat(types(dataOf(key))).as("data of " + key + " (Result<Boolean>)").contains("boolean");
        }
    }

    /** The DataSource entity of dolphinscheduler-dao; Jackson writes its java.util.Date fields as strings. */
    private static void assertDataSource(JsonNode schema, String what) {
        assertObject(schema, "the DataSource in " + what,
                "id", "userId", "userName", "name", "note", "type", "connectionParams", "createTime", "updateTime");
        assertIntegers(schema, "DataSource", "int32", "id", "userId");
        assertStrings(schema, "DataSource", "userName", "name", "note", "connectionParams", "createTime", "updateTime");
        assertEnum(schema, "DataSource", "type", DB_TYPE);
    }

    // ---- Schemas ----

    private static JsonNode dataOf(String key) {
        JsonNode envelope = responseSchema(operation(key), key);
        Map<String, JsonNode> props = properties(envelope);
        // Result has the fields code, msg and data, and Jackson also writes its public boolean isSuccess() and
        // isFailed() as success and failed.
        assertThat(props.keySet()).as("properties of the Result of " + key)
                .containsExactlyInAnyOrder("code", "msg", "data", "success", "failed");
        assertInteger(props.get("code"), "int32", "Result.code of " + key);
        assertThat(types(props.get("msg"))).as("Result.msg of " + key).contains("string");
        assertThat(types(props.get("success"))).as("Result.success of " + key).contains("boolean");
        assertThat(types(props.get("failed"))).as("Result.failed of " + key).contains("boolean");
        return rawProperty(envelope, "data");
    }

    /** The status codes of the 2xx responses of an operation. */
    private static Set<String> successStatuses(String key) {
        Set<String> success = new TreeSet<>();
        for (String status : fieldNames(operation(key).path("responses"))) {
            if (status.startsWith("2")) {
                success.add(status);
            }
        }
        return success;
    }

    /** PageInfo of dolphinscheduler-api: six Integer fields and the list of the page. */
    private static void assertPageInfo(JsonNode schema, String what, Consumer<JsonNode> item) {
        Map<String, JsonNode> props = properties(schema);
        assertThat(props.keySet()).as("properties of the PageInfo in " + what)
                .containsExactlyInAnyOrder("totalList", "total", "totalPage", "pageSize", "currentPage", "pageNo");
        JsonNode raw = resolve(schema);
        for (String name : Arrays.asList("total", "totalPage", "pageSize", "currentPage", "pageNo")) {
            assertInteger(rawProperty(raw, name), "int32", "PageInfo." + name + " in " + what);
        }
        assertArray(rawProperty(raw, "totalList"), "PageInfo.totalList in " + what, item);
    }

    private static void assertArray(JsonNode schema, String what, Consumer<JsonNode> item) {
        assertThat(types(schema)).as("type of " + what).contains("array");
        JsonNode items = attribute(schema, "items");
        assertThat(items != null && items.isObject()).as("items of " + what).isTrue();
        item.accept(items);
    }

    /** A JSON object with exactly these properties. */
    private static Map<String, JsonNode> assertObject(JsonNode schema, String what, String... names) {
        Map<String, JsonNode> props = properties(schema);
        assertThat(props.keySet()).as("properties of " + what).containsExactlyInAnyOrder(names);
        return props;
    }

    private static void assertStrings(JsonNode schema, String what, String... names) {
        JsonNode raw = resolve(schema);
        for (String name : names) {
            JsonNode property = rawProperty(raw, name);
            assertThat(types(property)).as(what + "." + name).contains("string");
            assertThat(enumOf(property)).as("enum of " + what + "." + name).isEmpty();
        }
    }

    private static void assertIntegers(JsonNode schema, String what, String format, String... names) {
        JsonNode raw = resolve(schema);
        for (String name : names) {
            assertInteger(rawProperty(raw, name), format, what + "." + name);
        }
    }

    private static void assertEnum(JsonNode schema, String what, String name, List<String> values) {
        assertThat(enumOf(rawProperty(resolve(schema), name))).as(what + "." + name).containsExactlyInAnyOrderElementsOf(values);
    }

    private static JsonNode responseSchema(JsonNode op, String key) {
        JsonNode responses = op.path("responses");
        String status = responses.has("201") ? "201" : "200";
        JsonNode response = resolve(responses.path(status));
        assertThat(response.isObject()).as(status + " response of " + key).isTrue();
        JsonNode content = response.path("content");
        // No 'produces' on the mappings: Spring writes the body with Jackson as JSON. '*/*' is how springdoc renders a
        // mapping without 'produces'. XML is possible too, because jackson-dataformat-xml is on the classpath.
        for (String mediaType : fieldNames(content)) {
            assertThat(mediaType).as("media type of the " + status + " response of " + key)
                    .isIn("application/json", "*/*", "application/xml", "text/xml");
        }
        JsonNode media = content.has("application/json") ? content.path("application/json") : content.path("*/*");
        assertThat(media.path("schema").isObject()).as("JSON schema of the " + status + " response of " + key).isTrue();
        return media.path("schema");
    }

    private static boolean isJsonBodyOperation(JsonNode op) {
        for (String key : JSON_BODY_OPERATIONS) {
            if (normalizedOperations().get(key) == op) {
                return true;
            }
        }
        return false;
    }

    // ---- Request parameters: a query parameter, or a field of a form body ----

    /** A request parameter of a handler, read from a query parameter or from a form body field. */
    private static final class Input {

        String name;
        String location;
        boolean required;
        JsonNode schema;
        JsonNode description;
    }

    /**
     * The @RequestParam inputs of an operation, by name. springdoc renders a @RequestParam of a POST or PUT without
     * 'consumes' as a query parameter; a form body (application/x-www-form-urlencoded or multipart/form-data) is also
     * a valid reading, since Spring reads @RequestParam from both. Path parameters are not inputs.
     */
    private static Map<String, Input> inputs(JsonNode op) {
        Map<String, Input> result = new LinkedHashMap<>();
        for (JsonNode p : parameters(op)) {
            if ("path".equals(p.path("in").asText())) {
                continue;
            }
            Input input = new Input();
            input.name = p.path("name").asText();
            input.location = p.path("in").asText();
            input.required = p.path("required").asBoolean(false);
            input.schema = p.path("schema");
            input.description = p.path("description");
            result.put(input.name, input);
        }
        JsonNode body = resolve(op.path("requestBody"));
        for (String mediaType : fieldNames(body.path("content"))) {
            if (isJsonBodyOperation(op)) {
                // A @RequestBody String: the request body test of the operation checks it.
                continue;
            }
            assertThat(mediaType).as("media type of the request body of " + op.path("operationId").asText()
                    + ": the handler takes @RequestParam only").isIn(FORM_MEDIA_TYPES.toArray());
            JsonNode schema = body.path("content").path(mediaType).path("schema");
            Set<String> required = required(schema);
            for (Map.Entry<String, JsonNode> property : rawProperties(schema).entrySet()) {
                Input input = new Input();
                input.name = property.getKey();
                input.location = "form";
                input.required = required.contains(property.getKey());
                input.schema = property.getValue();
                input.description = attribute(property.getValue(), "description");
                Input previous = result.put(input.name, input);
                assertThat(previous).as(input.name + " is both a parameter and a form field").isNull();
            }
        }
        return result;
    }

    private static Expectation expect(String key, String name) {
        Input input = inputs(operation(key)).get(name);
        assertThat(input).as("request parameter " + name + " of " + key).isNotNull();
        return new Expectation(input, name + " of " + key);
    }

    private static final class Expectation {

        private final Input input;
        private final String what;

        Expectation(Input input, String what) {
            this.input = input;
            this.what = what;
            assertThat(input.location).as("location of " + what).isIn("query", "form");
        }

        Expectation required() {
            assertThat(input.required).as(what + " is required").isTrue();
            return this;
        }

        Expectation optional() {
            assertThat(input.required).as(what + " is optional (required = false)").isFalse();
            return this;
        }

        Expectation integer(String format) {
            assertInteger(input.schema, format, what);
            return this;
        }

        Expectation string() {
            assertThat(types(input.schema)).as("type of " + what).contains("string");
            assertThat(DataSourceApiSpecTest.enumOf(input.schema)).as("enum of " + what).isEmpty();
            return this;
        }

        Expectation enumOf(List<String> values) {
            assertThat(types(input.schema)).as("type of " + what).contains("string");
            assertThat(DataSourceApiSpecTest.enumOf(input.schema)).as("enum of " + what).containsExactlyInAnyOrderElementsOf(values);
            return this;
        }

        Expectation withDefault(String value) {
            JsonNode d = attribute(input.schema, "default");
            assertThat(d.isMissingNode() || d.isNull()).as("default of " + what).isFalse();
            assertThat(d.asText()).as("default of " + what).isEqualTo(value);
            return this;
        }

        Expectation noDefault() {
            JsonNode d = attribute(input.schema, "default");
            assertThat(d.isMissingNode() || d.isNull()).as(what + " has no defaultValue in @RequestParam, but the specification has " + d).isTrue();
            return this;
        }

        Expectation description(String key) {
            assertThat(i18n(input.description)).as("description of " + what).isEqualTo(key);
            return this;
        }
    }

    // ---- Texts ----

    private static void assertTexts(String key, String summary, String descriptionKey) {
        JsonNode op = operation(key);
        // The summaries are not message keys of any bundle, so they are the same in both readings.
        assertThat(text(op.path("summary"))).as("summary of " + key).isEqualTo(summary);
        assertThat(i18n(op.path("description"))).as("description of " + key).isEqualTo(descriptionKey);
    }

    /** The i18n key of a text that is the key itself or its messages_en_US.properties value; the text otherwise. */
    private static String i18n(JsonNode node) {
        String text = text(node);
        for (Map.Entry<String, String> e : EN_US.entrySet()) {
            if (e.getValue().equals(text)) {
                return e.getKey();
            }
        }
        return text;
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

    /** "METHOD /path" with the path variables written as {}, without the context path. */
    private static Set<String> operations() {
        return new TreeSet<>(normalizedOperations().keySet());
    }

    /** "METHOD /path" with the path variable names kept, by operation. */
    private static Map<String, JsonNode> allOperations() {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> path : entries(spec.path("paths"))) {
            JsonNode item = resolve(path.getValue());
            for (Map.Entry<String, JsonNode> op : entries(item)) {
                if (HTTP_METHODS.contains(op.getKey())) {
                    result.put(op.getKey().toUpperCase() + " " + path.getKey(), op.getValue());
                }
            }
        }
        return result;
    }

    private static Map<String, JsonNode> normalizedOperations() {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            String method = op.getKey().substring(0, op.getKey().indexOf(' '));
            String path = op.getKey().substring(op.getKey().indexOf(' ') + 1);
            result.put(method + " " + normalizePath(path), op.getValue());
        }
        return result;
    }

    private static String normalizePath(String path) {
        String p = path.startsWith(CONTEXT_PATH + "/") ? path.substring(CONTEXT_PATH.length()) : path;
        if (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p.replaceAll("\\{[^}]*}", "{}");
    }

    private static JsonNode operation(String key) {
        JsonNode op = normalizedOperations().get(key);
        if (op == null) {
            return fail(key + " is not in the specification");
        }
        return op;
    }

    /** The path parameter for the n-th path variable of the operation, whatever its name. */
    private static JsonNode pathParameterAt(String key, JsonNode op, int index) {
        String path = null;
        for (Map.Entry<String, JsonNode> e : allOperations().entrySet()) {
            if (e.getValue() == op) {
                path = e.getKey().substring(e.getKey().indexOf(' ') + 1);
            }
        }
        List<String> variables = new ArrayList<>();
        Matcher matcher = Pattern.compile("\\{([^}]+)}").matcher(path);
        while (matcher.find()) {
            variables.add(matcher.group(1));
        }
        assertThat(variables.size()).as("path variables of " + key).isGreaterThan(index);
        for (JsonNode p : parameters(op)) {
            if ("path".equals(p.path("in").asText()) && variables.get(index).equals(p.path("name").asText())) {
                assertThat(p.path("required").asBoolean()).as("path parameter " + variables.get(index) + " of " + key + " is required").isTrue();
                return p;
            }
        }
        return fail("No path parameter " + variables.get(index) + " in " + key);
    }

    /** The parameters of the operation and of its path item, with $ref resolved. */
    private static List<JsonNode> parameters(JsonNode op) {
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode p : op.path("parameters")) {
            result.add(resolve(p));
        }
        for (JsonNode rawItem : spec.path("paths")) {
            JsonNode item = resolve(rawItem);
            boolean owner = false;
            for (Map.Entry<String, JsonNode> e : entries(item)) {
                owner |= e.getValue() == op;
            }
            if (!owner) {
                continue;
            }
            for (JsonNode p : item.path("parameters")) {
                JsonNode resolved = resolve(p);
                boolean overridden = false;
                for (JsonNode r : result) {
                    overridden |= r.path("name").equals(resolved.path("name")) && r.path("in").equals(resolved.path("in"));
                }
                if (!overridden) {
                    result.add(resolved);
                }
            }
        }
        return result;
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
                    if ("null".equals(parts.get(1 - i).path("type").asText()) && !"null".equals(parts.get(i).path("type").asText())) {
                        return resolve(parts.get(i));
                    }
                }
            }
        }
        return node;
    }

    /**
     * A keyword of a schema: on the node itself (OpenAPI 3.1 allows siblings of $ref, such as a default next to the
     * $ref of an enum), else in its allOf parts, else in the schema it refers to.
     */
    private static JsonNode attribute(JsonNode schema, String keyword) {
        if (schema == null || schema.isMissingNode()) {
            return schema;
        }
        if (schema.has(keyword)) {
            return schema.get(keyword);
        }
        for (JsonNode part : schema.path("allOf")) {
            JsonNode found = attribute(part, keyword);
            if (found != null && !found.isMissingNode()) {
                return found;
            }
        }
        if (schema.has("$ref")) {
            return attribute(resolve(schema), keyword);
        }
        JsonNode unwrapped = unwrapNullable(schema);
        return unwrapped != schema ? attribute(unwrapped, keyword) : schema.path(keyword);
    }

    /** The property schemas of a schema, merged over allOf, as written (not resolved). */
    private static Map<String, JsonNode> rawProperties(JsonNode schema) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        JsonNode resolved = resolve(schema);
        for (JsonNode part : resolved.path("allOf")) {
            result.putAll(rawProperties(part));
        }
        for (Map.Entry<String, JsonNode> e : entries(resolved.path("properties"))) {
            result.put(e.getKey(), e.getValue());
        }
        return result;
    }

    private static JsonNode rawProperty(JsonNode schema, String name) {
        JsonNode property = rawProperties(schema).get(name);
        assertThat(property).as("property " + name).isNotNull();
        return property;
    }

    /** The properties of a schema, merged over allOf, with each property schema resolved. */
    private static Map<String, JsonNode> properties(JsonNode schema) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> e : rawProperties(schema).entrySet()) {
            result.put(e.getKey(), resolve(e.getValue()));
        }
        return result;
    }

    /** The required properties of a schema, merged over allOf. */
    private static Set<String> required(JsonNode schema) {
        JsonNode resolved = resolve(schema);
        Set<String> result = new HashSet<>();
        for (JsonNode r : resolved.path("required")) {
            result.add(r.asText());
        }
        for (JsonNode part : resolved.path("allOf")) {
            result.addAll(required(part));
        }
        return result;
    }

    /** The types of a schema: OpenAPI 3.1 allows a list, such as [string, "null"]. */
    private static Set<String> types(JsonNode schema) {
        Set<String> result = new HashSet<>();
        if (schema == null || schema.isMissingNode()) {
            return result;
        }
        JsonNode resolved = resolve(schema);
        JsonNode type = resolved.path("type");
        if (type.isArray()) {
            for (JsonNode t : type) {
                result.add(t.asText());
            }
        } else if (type.isTextual()) {
            result.add(type.asText());
        }
        for (JsonNode part : resolved.path("allOf")) {
            result.addAll(types(part));
        }
        if (result.isEmpty() && resolved.path("enum").isArray() && resolved.path("enum").size() > 0
                && resolved.path("enum").get(0).isTextual()) {
            result.add("string");
        }
        return result;
    }

    private static void assertInteger(JsonNode schema, String format, String what) {
        assertThat(types(schema)).as("type of " + what).contains("integer");
        assertThat(attribute(schema, "format").asText()).as("format of " + what).isEqualTo(format);
    }

    private static List<String> enumOf(JsonNode schema) {
        List<String> result = new ArrayList<>();
        JsonNode values = attribute(schema, "enum");
        if (values != null) {
            for (JsonNode v : values) {
                if (!v.isNull()) {
                    result.add(v.asText());
                }
            }
        }
        return result;
    }

    private static void assertReferencesResolve(JsonNode node) {
        if (node.isObject()) {
            if (node.has("$ref") && node.get("$ref").isTextual()) {
                resolve(node);
            }
            for (JsonNode child : node) {
                assertReferencesResolve(child);
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                assertReferencesResolve(child);
            }
        }
    }

    private static List<Map.Entry<String, JsonNode>> entries(JsonNode node) {
        List<Map.Entry<String, JsonNode>> result = new ArrayList<>();
        Iterator<Map.Entry<String, JsonNode>> it = node.fields();
        while (it.hasNext()) {
            result.add(it.next());
        }
        return result;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> result = new ArrayList<>();
        Iterator<String> it = node.fieldNames();
        while (it.hasNext()) {
            result.add(it.next());
        }
        return result;
    }

    /** The path of a server URL, absolute or relative, without a trailing slash. */
    private static String urlPath(String url) {
        String path = url.replaceFirst("^[a-zA-Z][a-zA-Z0-9+.-]*://[^/]*", "");
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String text(JsonNode node) {
        return node == null ? "" : node.asText().replaceAll("\\s+", " ").trim();
    }
}
