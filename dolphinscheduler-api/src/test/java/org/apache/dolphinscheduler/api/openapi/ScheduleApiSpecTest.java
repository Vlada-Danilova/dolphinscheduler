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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * Checks docs/openapi/schedule-api.yaml, the OpenAPI specification of the nine operations of
 * SchedulerController under /projects/{projectCode}/schedules, against the code.
 */
class ScheduleApiSpecTest {

    private static final String SPEC = "docs/openapi/schedule-api.yaml";

    // server.servlet.context-path in dolphinscheduler-api/src/main/resources/application.yaml.
    private static final String CONTEXT_PATH = "/dolphinscheduler";

    private static final String SCHEDULES = "/projects/{}/schedules";
    private static final String BY_ID = SCHEDULES + "/{}";
    private static final String ONLINE = SCHEDULES + "/{}/online";
    private static final String OFFLINE = SCHEDULES + "/{}/offline";
    private static final String LIST = SCHEDULES + "/list";
    private static final String PREVIEW = SCHEDULES + "/preview";
    private static final String BY_CODE = SCHEDULES + "/update/{}";

    /**
     * The texts of @Tag, @Operation(description) and @Parameter(description) are i18n keys. springdoc 1.6.9
     * resolves them through the application MessageSource (PropertyResolverUtils.resolve), and the API server
     * configures spring.messages.basename=i18n/messages with Locale.US as the default locale (AppConfiguration).
     * Without that MessageSource, or with springdoc.disable-i18n, the keys stay as they are. Both readings are
     * correct for the code, so each text may be the key or its messages_en_US.properties value, nothing else, with
     * one choice for the whole file. A key without an en_US entry stays the key in both readings.
     * The typos of the messages ("work group", "os tenant code") are kept.
     */
    private static final Map<String, String> EN_US = new HashMap<>();

    static {
        EN_US.put("SCHEDULE_TAG", "schedule related operation");
        EN_US.put("CREATE_SCHEDULE_NOTES", "create schedule");
        EN_US.put("UPDATE_SCHEDULE_NOTES", "update schedule");
        EN_US.put("ONLINE_SCHEDULE_NOTES", "online schedule");
        EN_US.put("OFFLINE_SCHEDULE_NOTES", "offline schedule");
        EN_US.put("QUERY_SCHEDULE_LIST_PAGING_NOTES", "query schedule list paging");
        EN_US.put("DELETE_SCHEDULE_NOTES", "delete schedule by id");
        EN_US.put("QUERY_SCHEDULE_LIST_NOTES", "query schedule list");
        EN_US.put("PREVIEW_SCHEDULE_NOTES", "preview schedule");
        // UPDATE_SCHEDULE_BY_WORKFLOW_DEFINITION_CODE_NOTES has no message in any bundle: it stays the key.
        EN_US.put("PROJECT_CODE", "project code");
        EN_US.put("SCHEDULE_ID", "schedule id");
        EN_US.put("WORKFLOW_DEFINITION_CODE", "workflow definition code");
        EN_US.put("SCHEDULE", "schedule");
        EN_US.put("WARNING_TYPE", "warning type(sending strategy)");
        EN_US.put("WARNING_GROUP_ID", "warning group id");
        EN_US.put("FAILURE_STRATEGY", "failure strategy");
        EN_US.put("WORKER_GROUP", "work group");
        EN_US.put("TENANT_CODE", "os tenant code");
        EN_US.put("ENVIRONMENT_CODE", "environment code");
        EN_US.put("WORKFLOW_INSTANCE_PRIORITY", "workflow instance priority");
        EN_US.put("SEARCH_VAL", "search val");
        EN_US.put("PAGE_NO", "page no");
        EN_US.put("PAGE_SIZE", "page size");
    }

    // The constants of the enums of dolphinscheduler-common. They have no @JsonValue and Spring binds a request
    // parameter to an enum by its name, so the names are the values on the wire.
    private static final List<String> WARNING_TYPE = Arrays.asList("NONE", "SUCCESS", "FAILURE", "ALL");
    private static final List<String> FAILURE_STRATEGY = Arrays.asList("END", "CONTINUE");
    private static final List<String> PRIORITY = Arrays.asList("HIGHEST", "HIGH", "MEDIUM", "LOW", "LOWEST");
    private static final List<String> RELEASE_STATE = Arrays.asList("OFFLINE", "ONLINE");
    private static final List<String> MISSED_FIRE_POLICY = Arrays.asList("SKIP_MISSED", "FIRE_ONCE_NOW", "FIRE_ALL_MISSED");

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
    void coversExactlyTheOperationsOfSchedulerController() {
        assertThat(operations()).containsExactlyInAnyOrder(
                "POST " + SCHEDULES,
                "GET " + SCHEDULES,
                "PUT " + BY_ID,
                "DELETE " + BY_ID,
                "POST " + ONLINE,
                "POST " + OFFLINE,
                "POST " + LIST,
                "POST " + PREVIEW,
                "PUT " + BY_CODE);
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
        // ends with it and the paths start with /projects, or the paths themselves start with it.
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
            assertThat(i18n(tags.get(0))).as("@Tag(name = \"SCHEDULE_TAG\") on " + op.getKey()).isEqualTo("SCHEDULE_TAG");
        }
    }

    @Test
    void summariesAndDescriptionsAreTheOperationAnnotationTexts() {
        assertTexts("POST " + SCHEDULES, "createSchedule", "CREATE_SCHEDULE_NOTES");
        assertTexts("PUT " + BY_ID, "updateSchedule", "UPDATE_SCHEDULE_NOTES");
        assertTexts("POST " + ONLINE, "online", "ONLINE_SCHEDULE_NOTES");
        assertTexts("POST " + OFFLINE, "offline", "OFFLINE_SCHEDULE_NOTES");
        assertTexts("GET " + SCHEDULES, "queryScheduleListPaging", "QUERY_SCHEDULE_LIST_PAGING_NOTES");
        assertTexts("DELETE " + BY_ID, "deleteScheduleById", "DELETE_SCHEDULE_NOTES");
        assertTexts("POST " + LIST, "queryScheduleList", "QUERY_SCHEDULE_LIST_NOTES");
        assertTexts("POST " + PREVIEW, "previewSchedule", "PREVIEW_SCHEDULE_NOTES");
        assertTexts("PUT " + BY_CODE, "updateScheduleByWorkflowDefinitionCode", "UPDATE_SCHEDULE_BY_WORKFLOW_DEFINITION_CODE_NOTES");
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
    void projectCodeIsARequiredInt64PathParameterOfEveryOperation() {
        // Every handler takes @PathVariable long projectCode, except previewSchedule, whose @Parameters declare it
        // with in = PATH and @Schema(type = "integer", format = "int64") (the fix of upstream issue #18860).
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            JsonNode projectCode = pathParameterAt(op.getKey(), op.getValue(), 0);
            assertInteger(projectCode.path("schema"), "int64", "projectCode of " + op.getKey());
            assertThat(i18n(projectCode.path("description"))).as("description of projectCode of " + op.getKey())
                    .isEqualTo("PROJECT_CODE");
        }
    }

    @Test
    void scheduleIdsAreInt32AndTheWorkflowDefinitionCodeIsInt64() {
        // @PathVariable Integer id and @PathVariable(value = "code") long workflowDefinitionCode.
        for (String key : Arrays.asList("PUT " + BY_ID, "DELETE " + BY_ID, "POST " + ONLINE, "POST " + OFFLINE)) {
            JsonNode id = pathParameterAt(key, operation(key), 1);
            assertInteger(id.path("schema"), "int32", "schedule id of " + key);
            assertThat(i18n(id.path("description"))).as("description of the schedule id of " + key).isEqualTo("SCHEDULE_ID");
        }
        JsonNode code = pathParameterAt("PUT " + BY_CODE, operation("PUT " + BY_CODE), 1);
        assertInteger(code.path("schema"), "int64", "code of PUT " + BY_CODE);
        assertThat(i18n(code.path("description"))).as("description of the code of PUT " + BY_CODE).isEqualTo("WORKFLOW_DEFINITION_CODE");
    }

    @Test
    void createScheduleTakesTheScheduleSettings() {
        String key = "POST " + SCHEDULES;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key).containsExactlyInAnyOrder(
                "workflowDefinitionCode", "schedule", "warningType", "warningGroupId", "failureStrategy",
                "workerGroup", "tenantCode", "environmentCode", "workflowInstancePriority");
        expect(key, "workflowDefinitionCode").required().integer("int64").noDefault().description("WORKFLOW_DEFINITION_CODE");
        expect(key, "schedule").required().string().noDefault().description("SCHEDULE");
        expect(key, "warningType").optional().enumOf(WARNING_TYPE).withDefault("NONE").description("WARNING_TYPE");
        expect(key, "warningGroupId").optional().integer("int32").withDefault("1").description("WARNING_GROUP_ID");
        expect(key, "failureStrategy").optional().enumOf(FAILURE_STRATEGY).withDefault("CONTINUE").description("FAILURE_STRATEGY");
        expect(key, "workerGroup").optional().string().withDefault("default").description("WORKER_GROUP");
        expect(key, "tenantCode").optional().string().withDefault("default").description("TENANT_CODE");
        expect(key, "environmentCode").optional().integer("int64").withDefault("-1").description("ENVIRONMENT_CODE");
        expect(key, "workflowInstancePriority").optional().enumOf(PRIORITY).withDefault("MEDIUM").description("WORKFLOW_INSTANCE_PRIORITY");
    }

    @Test
    void updateScheduleTakesTheScheduleSettings() {
        String key = "PUT " + BY_ID;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key).containsExactlyInAnyOrder(
                "schedule", "warningType", "warningGroupId", "failureStrategy",
                "workerGroup", "tenantCode", "environmentCode", "workflowInstancePriority");
        expect(key, "schedule").required().string().noDefault().description("SCHEDULE");
        expect(key, "warningType").optional().enumOf(WARNING_TYPE).withDefault("NONE").description("WARNING_TYPE");
        expect(key, "warningGroupId").optional().integer("int32").withDefault("1").description("WARNING_GROUP_ID");
        // Unlike createSchedule, the default failure strategy of updateSchedule is "END".
        expect(key, "failureStrategy").optional().enumOf(FAILURE_STRATEGY).withDefault("END").description("FAILURE_STRATEGY");
        expect(key, "workerGroup").optional().string().withDefault("default").description("WORKER_GROUP");
        expect(key, "tenantCode").optional().string().withDefault("default").description("TENANT_CODE");
        expect(key, "environmentCode").optional().integer("int64").withDefault("-1").description("ENVIRONMENT_CODE");
        expect(key, "workflowInstancePriority").optional().enumOf(PRIORITY).withDefault("MEDIUM").description("WORKFLOW_INSTANCE_PRIORITY");
    }

    @Test
    void updateByWorkflowDefinitionCodeHasNoDefaultGroupOrPriority() {
        String key = "PUT " + BY_CODE;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key).containsExactlyInAnyOrder(
                "schedule", "warningType", "warningGroupId", "failureStrategy",
                "workerGroup", "tenantCode", "environmentCode", "workflowInstancePriority");
        expect(key, "schedule").required().string().noDefault().description("SCHEDULE");
        expect(key, "warningType").optional().enumOf(WARNING_TYPE).withDefault("NONE").description("WARNING_TYPE");
        // @RequestParam(value = "warningGroupId", required = false) int warningGroupId: no defaultValue. The annotation
        // says optional, but Spring cannot bind a missing value to a primitive int and fails the request. Both
        // required: false (the annotation) and required: true (the runtime) are accepted; a default is not.
        expect(key, "warningGroupId").integer("int32").noDefault().description("WARNING_GROUP_ID");
        expect(key, "failureStrategy").optional().enumOf(FAILURE_STRATEGY).withDefault("END").description("FAILURE_STRATEGY");
        expect(key, "workerGroup").optional().string().withDefault("default").description("WORKER_GROUP");
        expect(key, "tenantCode").optional().string().withDefault("default").description("TENANT_CODE");
        expect(key, "environmentCode").optional().integer("int64").withDefault("-1").description("ENVIRONMENT_CODE");
        // @RequestParam(value = "workflowInstancePriority", required = false) Priority: no defaultValue, so null.
        expect(key, "workflowInstancePriority").optional().enumOf(PRIORITY).noDefault().description("WORKFLOW_INSTANCE_PRIORITY");
    }

    @Test
    void previewTakesOnlyTheScheduleExpression() {
        String key = "POST " + PREVIEW;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key).containsExactly("schedule");
        expect(key, "schedule").required().string().noDefault().description("SCHEDULE");
    }

    @Test
    void pagingQueryTakesTheFilterAndThePage() {
        String key = "GET " + SCHEDULES;
        assertThat(inputs(operation(key)).keySet()).as("request parameters of " + key)
                .containsExactlyInAnyOrder("workflowDefinitionCode", "searchVal", "pageNo", "pageSize");
        for (Input input : inputs(operation(key)).values()) {
            assertThat(input.location).as("location of " + input.name + " of the GET operation").isEqualTo("query");
        }
        // workflowDefinitionCode has no @Parameter, so its description is not checked.
        expect(key, "workflowDefinitionCode").optional().integer("int64").withDefault("0");
        expect(key, "searchVal").optional().string().noDefault().description("SEARCH_VAL");
        // @RequestParam("pageNo") Integer pageNo and @RequestParam("pageSize") Integer pageSize: required, no default.
        expect(key, "pageNo").required().integer("int32").noDefault().description("PAGE_NO");
        expect(key, "pageSize").required().integer("int32").noDefault().description("PAGE_SIZE");
    }

    @Test
    void theOtherOperationsTakeOnlyThePathVariables() {
        for (String key : Arrays.asList("DELETE " + BY_ID, "POST " + ONLINE, "POST " + OFFLINE, "POST " + LIST)) {
            assertThat(inputs(operation(key))).as("request parameters of " + key).isEmpty();
            assertThat(operation(key).has("requestBody")).as(key + " has no request body").isFalse();
        }
    }

    @Test
    void theLoginUserIsNotARequestParameter() {
        // @RequestAttribute(SESSION_USER) User loginUser is set by LoginHandlerInterceptor, not sent by the client
        // (on deleteScheduleById it has no @Parameter(hidden = true), and it is still not a request parameter).
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
            for (JsonNode p : parameters(op.getValue())) {
                assertThat(p.path("name").asText()).as("parameter of " + op.getKey()).isNotIn("loginUser", "SESSION_USER", "session.user");
            }
            assertThat(inputs(op.getValue()).keySet()).as("request parameters of " + op.getKey()).doesNotContain("loginUser");
        }
    }

    @Test
    void successStatusesFollowResponseStatus() {
        // @ResponseStatus(HttpStatus.CREATED) on createSchedule and previewSchedule; the others answer 200.
        // ApiExceptionHandler answers errors with the same status, so no other 2xx status exists.
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("POST " + SCHEDULES, "201");
        expected.put("POST " + PREVIEW, "201");
        expected.put("GET " + SCHEDULES, "200");
        expected.put("PUT " + BY_ID, "200");
        expected.put("DELETE " + BY_ID, "200");
        expected.put("POST " + ONLINE, "200");
        expected.put("POST " + OFFLINE, "200");
        expected.put("POST " + LIST, "200");
        expected.put("PUT " + BY_CODE, "200");
        for (Map.Entry<String, String> e : expected.entrySet()) {
            Set<String> success = new TreeSet<>();
            for (String status : fieldNames(operation(e.getKey()).path("responses"))) {
                if (status.startsWith("2")) {
                    success.add(status);
                }
            }
            assertThat(success).as("2xx responses of " + e.getKey()).containsExactly(e.getValue());
        }
    }

    @Test
    void responsesAreTheResultEnvelopeWithTheDataOfTheHandler() {
        // Result<Schedule>
        for (String key : Arrays.asList("POST " + SCHEDULES, "PUT " + BY_ID, "PUT " + BY_CODE)) {
            assertScheduleSchema(dataOf(key), "Schedule", "data of " + key);
        }
        // Result<Boolean>
        for (String key : Arrays.asList("POST " + ONLINE, "POST " + OFFLINE)) {
            assertThat(types(dataOf(key))).as("data of " + key + " (Result<Boolean>)").contains("boolean");
        }
        // Result<List<String>>
        JsonNode preview = dataOf("POST " + PREVIEW);
        assertThat(types(preview)).as("data of preview (Result<List<String>>)").contains("array");
        assertThat(types(resolve(preview).path("items"))).as("items of the data of preview").contains("string");
        // Result<List<ScheduleVO>>
        JsonNode list = dataOf("POST " + LIST);
        assertThat(types(list)).as("data of list (Result<List<ScheduleVO>>)").contains("array");
        assertScheduleSchema(resolve(list).path("items"), "ScheduleVO", "items of the data of list");
        // The raw Result of queryScheduleListPaging and deleteScheduleById: only the envelope is fixed by the
        // handler signature.
        dataOf("GET " + SCHEDULES);
        dataOf("DELETE " + BY_ID);
    }

    @Test
    void operationsRequireTheTokenHeader() {
        // SwaggerConfiguration declares the apiKey scheme 'token' in the header 'token' as the global requirement and
        // clears it only for the paths that AppConfiguration excludes from the login interceptor; the schedule paths
        // are not excluded.
        for (Map.Entry<String, JsonNode> op : allOperations().entrySet()) {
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

    /** Schedule (dao entity) and ScheduleVO have the same property names; their Date fields are JSON strings. */
    private static void assertScheduleSchema(JsonNode schema, String type, String what) {
        Map<String, JsonNode> props = properties(schema);
        assertThat(props.keySet()).as("properties of " + type + " in " + what).containsExactlyInAnyOrder(
                "id", "workflowDefinitionCode", "workflowDefinitionName", "projectName", "definitionDescription",
                "startTime", "endTime", "timezoneId", "crontab", "missedFirePolicy", "failureStrategy", "warningType",
                "createTime", "updateTime", "userId", "userName", "releaseState", "warningGroupId",
                "workflowInstancePriority", "workerGroup", "tenantCode", "environmentCode", "environmentName");
        JsonNode raw = resolve(schema);
        assertInteger(rawProperty(raw, "id"), "int32", type + ".id");
        assertInteger(rawProperty(raw, "workflowDefinitionCode"), "int64", type + ".workflowDefinitionCode");
        assertInteger(rawProperty(raw, "userId"), "int32", type + ".userId");
        assertInteger(rawProperty(raw, "warningGroupId"), "int32", type + ".warningGroupId");
        assertInteger(rawProperty(raw, "environmentCode"), "int64", type + ".environmentCode");
        // java.util.Date is written with spring.jackson.date-format "yyyy-MM-dd HH:mm:ss"; ScheduleVO has String
        // startTime and endTime. Only the type is checked, not the format.
        for (String name : Arrays.asList("startTime", "endTime", "createTime", "updateTime", "timezoneId", "crontab",
                "workflowDefinitionName", "projectName", "definitionDescription", "userName", "workerGroup", "tenantCode",
                "environmentName")) {
            assertThat(types(props.get(name))).as(type + "." + name).contains("string");
        }
        assertThat(enumOf(rawProperty(raw, "missedFirePolicy"))).as(type + ".missedFirePolicy").containsExactlyInAnyOrderElementsOf(MISSED_FIRE_POLICY);
        assertThat(enumOf(rawProperty(raw, "failureStrategy"))).as(type + ".failureStrategy").containsExactlyInAnyOrderElementsOf(FAILURE_STRATEGY);
        assertThat(enumOf(rawProperty(raw, "warningType"))).as(type + ".warningType").containsExactlyInAnyOrderElementsOf(WARNING_TYPE);
        assertThat(enumOf(rawProperty(raw, "releaseState"))).as(type + ".releaseState").containsExactlyInAnyOrderElementsOf(RELEASE_STATE);
        assertThat(enumOf(rawProperty(raw, "workflowInstancePriority"))).as(type + ".workflowInstancePriority").containsExactlyInAnyOrderElementsOf(PRIORITY);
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
            assertThat(mediaType).as("media type of the request body of " + op.path("operationId").asText()
                    + ": the handlers take @RequestParam only").isIn(FORM_MEDIA_TYPES.toArray());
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
            assertThat(ScheduleApiSpecTest.enumOf(input.schema)).as("enum of " + what).isEmpty();
            return this;
        }

        Expectation enumOf(List<String> values) {
            assertThat(types(input.schema)).as("type of " + what).contains("string");
            assertThat(ScheduleApiSpecTest.enumOf(input.schema)).as("enum of " + what).containsExactlyInAnyOrderElementsOf(values);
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
