/*
 * verinice.veo
 * Copyright (C) 2020  Jochen Kemnade.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.veo.rest

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get

import org.spockframework.spring.EnableSharedInjection
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpStatus
import org.springframework.test.web.servlet.MockMvc

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonSubTypes

import org.veo.categories.MapGetProperties
import org.veo.core.VeoSpringSpec
import org.veo.core.entity.ElementType
import org.veo.core.entity.TaskType
import org.veo.core.entity.definitions.attribute.AttributeDefinition

import groovy.json.JsonSlurper
import spock.lang.Ignore
import spock.lang.Shared
import spock.util.mop.Use

@AutoConfigureMockMvc
@EnableSharedInjection
@Use(MapGetProperties)
class SwaggerSpec extends VeoSpringSpec {

    @Autowired
    @Shared
    private MockMvc mvc

    @Shared
    Map parsedApiDocs

    final static schemaPrefix = '#/components/schemas/'

    def setupSpec() {
        parsedApiDocs = new JsonSlurper().parseText(apiDocsString)
    }

    def "Swagger documentation is available"() {
        when:
        def response = mvc.perform(get('/swagger-ui.html')).andReturn().response
        def redirectedUrl = response.redirectedUrl

        then:
        redirectedUrl != null

        when:
        response = mvc.perform(get(redirectedUrl)).andReturn().response

        then:
        response.contentAsString.contains('Swagger UI')

        and:
        apiDocsString.contains('verinice.VEO')
    }

    def "Swagger index page does not load Petstore API"() {
        when:
        def response = mvc.perform(get('/swagger-ui/index.html')).andReturn().response
        def pageContent = response.contentAsString

        then:
        pageContent.contains('Swagger UI')
        !pageContent.contains('petstore')
    }

    def "operation documentation is complete for #op.method #op.path"(op) {
        expect:
        op.documentation.summary != null

        where:
        op << parsedApiDocs
                .paths
                .entrySet()
                .collectMany{ path ->
                    path.value.entrySet().collect{
                        [
                            path: path.key,
                            method: it.key,
                            documentation: it.value
                        ]
                    }
                }
    }

    def "createdAt and updatedAt are read-only"() {
        when:
        def assetDtoSchema = parsedApiDocs.components.schemas.FullAssetDto

        then:
        assetDtoSchema.properties.createdAt != null
        assetDtoSchema.properties.createdAt.readOnly == true
        assetDtoSchema.properties.createdAt != null
        assetDtoSchema.properties.updatedAt.readOnly == true
    }

    def "domain association schemas contain the expected fields"() {
        given:
        def schemas = parsedApiDocs.components.schemas

        expect:
        // TODO #2542 in the legacy DTO schema, the property list must remain the same. But in the new DTO schema, 'customAspects' and
        //  'links' must also be present
        def domainAssociationSchema = schemas.DomainAssociationDto
        domainAssociationSchema.properties.keySet() ==~ [
            'subType',
            'status',
            'decisionResults',
            'appliedCatalogItem'
        ]
    }

    def "AbstractRiskDto is mapped correctly"() {
        expect:
        with(getSchema('AbstractRiskDto')) {
            it.properties.keySet() ==~ [
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'designator',
                'scenario',
                'mitigation',
                'riskOwner',
                'domains',
                '_self'
            ]
            it.properties.scenario == [$ref: '#/components/schemas/IdRefScenario']
            it.properties.mitigation == [
                $ref: '#/components/schemas/IdRefControl',
                description: 'This risk is mitigated by this control or control-composite.'
            ]
            it.properties.riskOwner == [
                $ref: '#/components/schemas/IdRefPerson',
                description: 'The accountable point-of-contact for this risk.'
            ]
            it.properties.domains == [
                type: 'object',
                additionalProperties: [
                    $ref: '#/components/schemas/RiskDomainAssociationDto'
                ],
                description: 'Key is a domain-ID, values are the reference to the domain and its available risk definitions'
            ]
            it.properties.designator.deprecated == true
            it.required == ['designator', 'scenario']
        }
    }

    def "ScopeRiskDto is mapped correctly"() {
        expect:
        with(getSchema('ScopeRiskDto')) {
            it.properties == null
            it.allOf == [
                [$ref: '#/components/schemas/AbstractRiskDto'],
                [
                    type      : 'object',
                    properties: [
                        scope: [
                            $ref    : '#/components/schemas/IdRefScope',
                            readOnly: true
                        ]
                    ]
                ]
            ]

            it.required == [
                'designator',
                'scenario',
                'scope'
            ]
        }
    }

    def "IdRefScope is mapped correctly"() {
        expect:
        with(getSchema('IdRefScope')) {
            it.properties.keySet() ==~ [
                'displayName',
                'name',
                'id',
                'targetUri',
                'abbreviation',
                'designator',
                'type'
            ]
            it.properties.targetUri == [
                type       : 'string',
                format     : 'uri',
                description: 'The resource URL of the referenced entity.',
                example    : 'http://<api.veo.example>/veo/<entitytype>/<00000000-0000-0000-0000-000000000000>',
                maxLength  : 255,
                minLength  : 1
            ]
            it.properties.type == [
                type: 'string',
                readOnly: true
            ]
            it.properties.designator == [
                type: 'string',
                readOnly: true,
                deprecated: true
            ]
            it.required == ['targetUri']
        }
    }

    def "IdRefScenario is mapped correctly"() {
        expect:
        with(getSchema('IdRefScenario')) {
            it.properties.keySet() ==~ [
                'displayName',
                'name',
                'id',
                'targetUri',
                'abbreviation',
                'designator',
                'type'
            ]
            it.properties.targetUri == [
                type       : 'string',
                format     : 'uri',
                description: 'The resource URL of the referenced entity.',
                example    : 'http://<api.veo.example>/veo/<entitytype>/<00000000-0000-0000-0000-000000000000>',
                maxLength  : 255,
                minLength  : 1
            ]
            it.properties.type == [
                type: 'string',
                readOnly: true
            ]
            it.properties.designator == [
                type: 'string',
                readOnly: true,
                deprecated: true
            ]
            it.required == ['targetUri']
        }
    }

    def "decision rule ref values are mapped correctly"() {
        given:
        def schemas = parsedApiDocs.components.schemas

        expect:
        def scopeDomainAssociationSchema = schemas.ScopeDomainAssociationDto
        scopeDomainAssociationSchema.properties.decisionResults.additionalProperties.'$ref' == "#/components/schemas/DecisionResult"
    }

    def "link attributes are not required"() {
        given:
        def customLinkDtoSchema = parsedApiDocs.components.schemas.CustomLinkDto

        expect:
        !customLinkDtoSchema.required.contains("attributes")
    }

    def "allowed entity schema types are listed"() {
        given: "existing entity types"
        def schemaTypes = ElementType.values()*.singularTerm.sort()

        when: "fetching allowed schemas from OpenAPI parameter doc"
        List<String> allowedTypes = parsedApiDocs.paths["/schemas/{type}"].get.parameters[0].schema.enum

        then: "they also contain all entity types"
        allowedTypes.sort() == schemaTypes
    }

    def "endpoint documentation is correct for GetIncarnationDescriptionUseCase"() {
        when: "retrieving the information about the endpoint"
        def endPointInfo = parsedApiDocs.paths["/units/{unitId}/domains/{domainId}/incarnation-descriptions"]

        then: "the information is found"
        endPointInfo != null

        and: 'it handles get requests'
        endPointInfo.get != null

        and: 'it contains information about the query parameters'
        with(endPointInfo.get.parameters[2]) {
            name == 'itemIds'
            it.in == 'query'
            required == true
            with(schema) {
                type == 'array'
                items == ['type': 'string']
            }
        }
    }

    def "endpoint documentation is correct for translation controller"() {
        when: "retrieving the information about the endpoint"
        def endPointInfo = parsedApiDocs.paths["/translations"]

        then: "the information is found"
        endPointInfo != null

        and: 'it handles get requests'
        endPointInfo.get != null

        and: 'it contains information about the query parameters'
        with(endPointInfo.get) {
            summary == 'Retrieves a map of UI translation key-value pairs.'
            responses['200'].content['application/json'].schema['$ref'] == '#/components/schemas/TranslationsDto'
        }

        when:
        def translationsSchema = parsedApiDocs.components.schemas.TranslationsDto

        then:
        with(translationsSchema) {
            it.description == 'Translations for an entity type'
            it.properties.containsKey('lang')
            with(it.properties.lang) {
                it.description == 'The keys are language codes, the values are the translations'
                it.additionalProperties.'$ref' == '#/components/schemas/TranslationDto'
            }
        }

        when:
        def translationSchema = parsedApiDocs.components.schemas.TranslationDto

        then:
        with(translationSchema) {
            it.description == 'Translations for an entity type in a specific language'
            it.type == 'object'
            it.additionalProperties == [type: 'string']
        }
    }

    def "endpoint documentation is correct for GET /domains/{id}/catalog-items/type-count"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/domains/{id}/catalog-items/type-count"].get

        expect: "that the correct schema is used"
        endPointInfo.responses['200'].content['application/json'].schema['$ref'] == '#/components/schemas/CatalogItemsTypeCount'

        when:
        def schema = parsedApiDocs.components.schemas.CatalogItemsTypeCount

        then:
        schema.readOnly
        schema.example instanceof Map
    }

    def "endpoint documentation is correct for GET /domains/updates"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/domains/updates"].get

        expect: "that the correct schema is used"
        endPointInfo.responses['200'].content['application/json'].schema == [
            type: 'array',
            items: [$ref: '#/components/schemas/UpdatableDomainDto']
        ]
    }

    def "UpdatableDomainDto is well-documented"() {
        expect:
        with(getSchema('UpdatableDomainDto')) {
            it.readOnly == true
            it.description == "A summary of available updates for a domain - a client must be updated to the next major version before it can be updated to the major version after next. Therefore, not all available updates can be performed directly."
            it.properties.keySet() ==~ [
                "domain",
                "allUpdates",
                "possibleUpdates",
                "latestUpdate",
                "latestPossibleUpdate"
            ]
            it.properties.domain == [
                $ref: '#/components/schemas/DomainBaseIdRefDomain'
            ]
            it.properties.allUpdates == [
                type: "array",
                items: [$ref: '#/components/schemas/DomainBaseIdRefDomainTemplate'],
                description: "All available newer versions of the domain",
            ]
            it.properties.possibleUpdates == [
                type: "array",
                items: [$ref: '#/components/schemas/DomainBaseIdRefDomainTemplate'],
                description: "All newer versions that the client can be updated to directly",
            ]
            it.properties.latestUpdate == [
                $ref: '#/components/schemas/DomainBaseIdRefDomainTemplate',
                description: "The latest available version of the domain",
            ]
            it.properties.latestPossibleUpdate == [
                $ref: '#/components/schemas/DomainBaseIdRefDomainTemplate',
                description: "The latest version that the client can be updated to directly",
            ]

            it.required ==~ [
                "domain",
                "allUpdates",
                "possibleUpdates",
                "latestUpdate",
            ]
        }
    }

    def "endpoint documentation is correct for GET /domains/{domainId}/update"() {
        given:
        def endPointInfo = parsedApiDocs.paths["/domains/{domainId}/update"].post

        expect:
        endPointInfo.parameters.size() == 2
        with(endPointInfo.parameters[0]) {
            it.name == "domainId"
            it["in"] == "path"
            it.required
            it.schema == [
                type: "string",
                format: "uuid"
            ]
        }
        with(endPointInfo.parameters[1]) {
            it.name == "template"
            it["in"] == "query"
            it.required
            it.schema == [
                type: "string",
                format: "uuid"
            ]
        }

        and:
        endPointInfo.responses.size() == 3
        with(endPointInfo.responses['201']) {
            it.description == "Client updated to new domain version"
            it.content['application/json'].schema == [
                $ref: '#/components/schemas/ApiResponseBody'
            ]
        }
        with(endPointInfo.responses['404']) {
            it.description == "Domain or domain template not found"
            it.content['application/json'].schema == [
                $ref: '#/components/schemas/ApiResponseBody'
            ]
        }
        with(endPointInfo.responses['409']) {
            it.description == "Update failed due to conflicted elements"
            it.content['application/json'].schema == [
                $ref: '#/components/schemas/DomainUpdateFailedResponseBody'
            ]
        }
    }

    def "endpoint documentation is correct for GET /domain-templates"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/domain-templates"].get

        expect: "that the correct schema is used"
        endPointInfo.responses['200'].content['application/json'].schema == [
            type: 'array',
            items: [$ref: '#/components/schemas/DomainTemplateMetadataDto']
        ]

        and: "that the schema only contains metadata"
        with(parsedApiDocs.components.schemas.DomainTemplateMetadataDto) {
            properties.name != null
            properties.riskDefinitions == null
        }
    }

    def "endpoint documentation is correct for POST /content-creation/domain-templates"() {
        expect:
        with(parsedApiDocs.paths["/content-creation/domain-templates"].post) {
            with(
                    it.requestBody) {
                        required == true
                        content.keySet() ==~ [
                            'multipart/form-data',
                            'application/json'
                        ]
                        content['application/json'] == [schema: [$ref: '#/components/schemas/ExportDomainTemplateDto']]
                        content['multipart/form-data'] == [
                            schema: [
                                type: 'object',
                                properties: [
                                    file: [type: 'string', format: 'binary']
                                ],
                                required: ['file']
                            ]
                        ]
                    }
            it.security ==~ [
                [ApiKeyAuth: []],
                [OAuth2: []]
            ]
        }
    }

    def "attribute definition types are mapped"() {
        given: "correct map of sub types extracted from the jackson annotation"
        def expectedSubTypeMap = AttributeDefinition
                .getAnnotation(JsonSubTypes)
                .value()
                .collectEntries {
                    [
                        it.name(),
                        "#/components/schemas/${it.value().simpleName}"
                    ]
                }

        expect: "that the docs contain the expected mapping"
        with(parsedApiDocs.components.schemas.AttributeDefinition) {
            discriminator.mapping == expectedSubTypeMap
        }
    }

    def "endpoint documentation is correct for POST /admin/domain-templates/{templateId}/create-domains-in-all-clients"() {
        when: "retrieving the information about the endpoint"
        def endPointInfo = parsedApiDocs.paths["/admin/domain-templates/{templateId}/create-domains-in-all-clients"]

        then: "the information is found"
        endPointInfo != null

        and: 'it handles post requests'
        endPointInfo.post != null

        and: 'it has a meaningful description'
        endPointInfo.post.summary == 'Creates domains from a domain template'

        and: 'it contains information about the query parameters'
        def params = endPointInfo.post.parameters
        params.size() == 1

        with(params.first()) {
            name == 'templateId'
            it.in == 'path'
            required == true
            with(schema) {
                type == 'string'
                format == 'uuid'
            }
        }
    }

    def "endpoint documentation is correct for ExportDomainUseCase"() {
        when: "retrieving the information about the endpoint"
        def endPointInfo = parsedApiDocs.paths["/domains/{id}/export"]

        then: "the information is found"
        endPointInfo != null

        and: 'it handles get requests'
        endPointInfo.get != null

        and: 'it has a meaningful description'
        endPointInfo.get.summary == 'Export a domain'

        and: 'it contains information about the query parameters'
        with(endPointInfo.get.parameters[0]) {
            name == 'id'
            it.in == 'path'
            required == true
            it.schema == [
                type: 'string',
                format: 'uuid',
            ]
        }
    }

    def "endpoint documentation is correct for CreateDomainTemplateUseCase"() {
        when: "retrieving the information about the endpoint"
        def endPointInfo = parsedApiDocs.paths["/content-creation/domains/{id}/template"]

        then: "the information is found"
        endPointInfo != null

        and: 'it handles post requests'
        endPointInfo.post != null

        and: 'it has a meaningful description'
        endPointInfo.post.summary == 'Creates a domain template from a domain'

        and: 'parameter is described'
        with(endPointInfo.post.parameters[0]) {
            name == 'id'
            required == true
        }
        with(endPointInfo.post.requestBody) {
            required == true
        }
    }

    def "endpoint documentation is correct for GetElementStatusCountUseCase"() {
        when: "retrieving the information about the endpoint"
        def endPointInfo = parsedApiDocs.paths["/domains/{id}/element-status-count"]

        then: "the information is found"
        endPointInfo != null

        and: 'it handles get requests'
        endPointInfo.get != null

        and: 'it has a meaningful description'
        endPointInfo.get.summary == 'Retrieve element counts grouped by subType and status'

        and: 'parameter is described'
        with(endPointInfo.get.parameters[0]) {
            name == 'id'
            it.in == 'path'
            required == true
        }
        with(endPointInfo.get.parameters[1]) {
            name == 'unit'
            it.in == 'query'
            required == true
            description ==~ /UUID of the containing unit.*/
        }
    }

    def "endpoint documentation is correct for POST /content-creation/domains"() {
        given:
        def endPointInfo = parsedApiDocs.paths["/content-creation/domains"].post

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['201'].content['application/json'].schema == [$ref: '#/components/schemas/ApiResponseBody']
        }
    }

    def "endpoint documentation is correct for PUT /content-creation/domains/{id}/element-type-definitions/{type}"() {
        given:
        def endPointInfo = parsedApiDocs.paths["/content-creation/domains/{id}/element-type-definitions/{type}"].put

        expect:
        with(endPointInfo.parameters.last()) {
            it.name == 'type'
            it.in == 'path'
            it.required == true
            it.schema == [
                type: 'string',
                enum: [
                    'asset',
                    'control',
                    'document',
                    'incident',
                    'person',
                    'process',
                    'scenario',
                    'scope'
                ]
            ]
        }
    }

    def "endpoint documentation is correct for GET /admin/unit-count"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/admin/unit-count"].get

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['200'].content['application/json'].schema == [type: 'integer', format: 'int64']
            it.security == [[ApiKeyAuth: []]]
        }
    }

    def "endpoint documentation is correct for POST /admin/messages"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/admin/messages"].post

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['200'].content['application/json'].schema == [$ref: '#/components/schemas/ApiResponseBody']
            it.security ==~ [
                [ApiKeyAuth: []],
                [OAuth2: []]
            ]
        }
    }

    def "endpoint documentation is correct for PUT /admin/messages/{messageId}"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/admin/messages/{messageId}"].put

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['200'].content['application/json'].schema == [$ref: '#/components/schemas/ApiResponseBody']
            it.security ==~ [
                [ApiKeyAuth: []],
                [OAuth2: []]
            ]
        }
    }

    def "endpoint documentation is correct for DELETE /admin/messages/{messageId}"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/admin/messages/{messageId}"].delete

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['200'].content['application/json'].schema == [$ref: '#/components/schemas/ApiResponseBody']
            it.security ==~ [
                [ApiKeyAuth: []],
                [OAuth2: []]
            ]
        }
    }

    def "endpoint documentation is correct for GET /messages"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/messages"].get

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['200'].content['application/json'] == [:]
            it.security ==~ [
                [ApiKeyAuth: []],
                [OAuth2: []]
            ]
        }
    }

    def "endpoint documentation is correct for POST /{unitId}/incarnations"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/units/{unitId}/incarnations"].post

        expect: "that the correct schema is used"
        with(endPointInfo) {
            it.responses['201'].content['application/json'].schema == [
                type: 'array',
                description: 'A reference list of the created elements',
                items: [$ref: '#/components/schemas/ElementInDomainIdRef']
            ]
        }
    }

    def "Security scheme documentation is complete"() {
        expect:
        with(parsedApiDocs.components.securitySchemes) {
            it.keySet() ==~ ['OAuth2', 'ApiKeyAuth']
            it.ApiKeyAuth == [type: 'apiKey', in: 'header', name: 'X-API-KEY', description: 'API key authentication']
        }
    }

    def "Content schema for #method request to #path, response status #status is ApiResponseBody"() {
        expect:
        statusInfo.content == ['application/json': [schema: [$ref: '#/components/schemas/ApiResponseBody']]]

        where:
        [
            path,
            method,
            status,
            statusInfo
        ] << parsedApiDocs.paths.collectMany { path, pathData->
            pathData.collectMany { method, methodData ->
                methodData.responses.findAll {
                    HttpStatus.resolve(it.key as int).is4xxClientError()
                }.collect{ status, statusInfo->
                    return [
                        path: path, method: method, status: status, statusInfo: statusInfo
                    ]
                }
            }
        }.tap {
            removeIf {
                (it.path == '/domains/{domainId}/update' && it.method == 'post' // uses specific schema and has a separate test
                )
            }
        }
    }

    def "endpoint documentation is correct for GET /scopes"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/scopes"].get

        expect: "that the correct schema is used"
        with(endPointInfo.responses['200']) {
            it.description == 'Scopes loaded'
            it.content['application/json'].schema == [$ref: '#/components/schemas/PageDtoFullScopeDto']
        }
    }

    def "endpoint documentation is correct for GET /scopes/{uuid}/members"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/scopes/{uuid}/members"].get

        expect: "that the correct schema is used"
        endPointInfo.responses['200'].content['application/json'].schema == [type: 'array', items: [$ref: '#/components/schemas/AbstractElementDto']]
    }

    def "endpoint documentation is correct for GET /domains/{domainId}/scopes/{uuid}/members"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/domains/{domainId}/scopes/{uuid}/members"].get

        expect: "that the correct schema is used"
        endPointInfo.responses['200'].content['application/json'].schema == [type: 'array', items: [$ref: '#/components/schemas/FullElementInDomainDto']]
    }

    def "endpoint documentation is correct for GET /domains/{domainId}/persons"() {
        given: "the endpoint docs"
        def endPointInfo = parsedApiDocs.paths["/domains/{domainId}/persons"].get

        expect: "that the correct schema is used"
        endPointInfo.responses['200'].content['application/json'].schema == [$ref: '#/components/schemas/PageDtoFullPersonInDomainDto']

        and: 'that the parameters are properly documented'
        with(endPointInfo.parameters) {
            it*.name ==~ [
                'domainId',
                'unit',
                'displayName',
                'abbreviation',
                'subType',
                'status',
                'childElementIds',
                'hasParentElements',
                'hasChildElements',
                'description',
                'designator',
                'name',
                'updatedBy',
                'username',
                'size',
                'page',
                'sortBy',
                'sortOrder'
            ]
            with(it.find{it.name == 'username'}) {
                it.description == 'filter persons by associated username - pass empty string to fetch persons with no username'
                it.required == false
                it.schema == [type: 'string']
            }
        }
    }

    def "security is configured globally"() {
        expect:
        with(parsedApiDocs.security) {
            size() == 1
            it[0].OAuth2.size() == 0
        }
    }

    def "No unexpected security overrides are present for #op.method #op.path"(op) {
        expect:
        !('security' in op.documentation.keySet())

        where:
        op << parsedApiDocs
                .paths
                .entrySet()
                .collectMany{ path ->
                    path.value.entrySet().collect{
                        [
                            path: path.key,
                            method: it.key,
                            documentation: it.value
                        ]
                    }
                }.tap {
                    removeIf {
                        (it.path == '/admin/unit-count' && it.method == 'get' // has API key auth
                                || it.path == '/messages' && it.method == 'get' // has API key auth
                                || it.path.startsWith('/admin/messages') && it.method in [
                                    'post',
                                    'put',
                                    'delete'
                                ] // has API key auth
                                || it.path == '/content-creation/domain-templates' && it.method == 'post' // has API key auth
                                || it.path == '/admin/domain-templates/{templateId}/create-domains-in-all-clients' && it.method == 'post' // has API key auth
                        )
                    }
                }
    }

    def "Unit parameter in profile update endpoint is documented"() {
        when:
        def endPointInfo = parsedApiDocs.paths["/content-creation/domains/{domainId}/profiles/{profileId}"]

        then:
        with(endPointInfo.put.parameters.find{
            it.name == 'unit'
        }) {
            description == 'Pass a unit ID to overwrite all items in the profile with new profile items created from the elements in that unit. Omit unit ID to leave current profile items untouched.'
        }
    }

    def "No component schema for #type"() {
        given:
        def componentSchemas = parsedApiDocs.components.schemas

        expect:
        componentSchemas[type] == null

        where:
        type << [
            'MappingJacksonValue',
            'ProbabilityRef',
            'CategoryRef',
            'ImpactRef',
            'RiskDefinitionRef',
            'ImplementationStatusRef',
            'DecisionRef',
            'RiskRef',
            'ReqImplRef',
            'TypeDefinition',
            'ElementInDomainIdRefElement'
        ] +
        // work around https://github.com/swagger-api/swagger-core/issues/3323
        ElementType.values().collect {
            'ElementInDomainIdRef'+it.type.simpleName
        }
    }

    @Ignore("No deprecated types at the moment")
    def "#type schema is deprecated"() {
        given:
        def componentSchemas = parsedApiDocs.components.schemas

        expect:
        componentSchemas[type].deprecated

        where:
        type << []
    }

    def "#method on #endpoint is deprecated"() {
        expect:
        parsedApiDocs.paths[endpoint][method.toLowerCase()].deprecated

        where:
        endpoint                                                                       | method
        '/content-creation/domains/{id}/element-type-definitions/{type}/object-schema' | 'POST'
        '/schemas/{type}'                                                              | 'GET'
        '/assets/{uuid}/inspection'                                                    | 'GET'
        '/controls/{uuid}/inspection'                                                  | 'GET'
        '/documents/{uuid}/inspection'                                                 | 'GET'
        '/incidents/{uuid}/inspection'                                                 | 'GET'
        '/persons/{uuid}/inspection'                                                   | 'GET'
        '/processes/{uuid}/inspection'                                                 | 'GET'
        '/scenarios/{uuid}/inspection'                                                 | 'GET'
        '/scopes/{uuid}/inspection'                                                    | 'GET'
    }

    def "Inspection schema is complete"() {
        expect:
        with(getSchema('Inspection')) {
            it.description == '''Dynamic check to be performed on elements. An inspection can find a problem with an element, direct the user's attention to the problem and suggest actions that would fix the problem. An inspection defines a condition and some suggestions. If the inspection is run on an element and the condition is true, the suggestions are presented to the user.'''
            with(it.properties) {
                it.keySet() ==~ [
                    'severity',
                    'description',
                    'elementType',
                    'elementSubType',
                    'condition',
                    'suggestions'
                ]
                with(it.elementType) {
                    it.description == 'Element type (singular term) that this inspection applies to. If this is null, the inspection applies to all element types.'
                }
                it.condition == [$ref: '#/components/schemas/VeoExpression']
                with(it.suggestions) {
                    it.type == 'array'
                    it.items == [$ref: '#/components/schemas/Suggestion']
                }
            }
        }
    }

    def "Suggestion schema is complete"() {
        expect:
        with(getSchema('Suggestion')) {
            it.description == 'Suggests an action to the user that would fix an inspection finding'
            it.properties.keySet() ==~ ['type']
            it.discriminator == [
                propertyName: 'type',
                mapping: [
                    addPart: '#/components/schemas/AddPartSuggestion']
            ]
        }
    }

    def "AddPartSuggestion schema is complete"() {
        expect:
        with(getSchema('AddPartSuggestion')) {
            it.description == '''Suggests adding a part to the composite element'''
            it.properties == null
            it.allOf.size() == 2
            with(it.allOf) {
                with(it.find{
                    it.type == 'object'
                }) {
                    with(it.properties) {
                        it.keySet() ==~ ['partSubType']
                        with(it.partSubType) {
                            it.description == 'Suggested sub type for the new part'
                        }
                    }
                }
                it.find{
                    it.type != 'object'
                } == [$ref: '#/components/schemas/Suggestion']
            }
        }
    }

    def "AttributeDefinition schema is complete"() {
        expect:
        with(getSchema('AttributeDefinition')) {
            it.description == 'Defines validation rules for an attribute in a custom aspect or link'
            it.discriminator == [
                propertyName: 'type',
                mapping: [
                    boolean: '#/components/schemas/BooleanAttributeDefinition',
                    date: '#/components/schemas/DateAttributeDefinition',
                    dateTime: '#/components/schemas/DateTimeAttributeDefinition',
                    enum: '#/components/schemas/EnumAttributeDefinition',
                    externalDocument: '#/components/schemas/ExternalDocumentAttributeDefinition',
                    integer: '#/components/schemas/IntegerAttributeDefinition',
                    list: '#/components/schemas/ListAttributeDefinition',
                    text: '#/components/schemas/TextAttributeDefinition',
                    duration: '#/components/schemas/DurationAttributeDefinition'
                ]
            ]
        }
    }

    def "DurationAttributeDefinition is well-documented"() {
        expect:
        getSchema('DurationAttributeDefinition') == [
            description : 'An attribute that represents a duration, coded as an ISO 8601 duration string, e.g. P3D or PT1H',
            allOf: [
                [$ref: '#/components/schemas/AttributeDefinition']
            ]
        ]
    }

    def "VeoExpression is well-documented"() {
        expect:
        with(getSchema('VeoExpression')) {
            it.description == 'Extract a value from an element in the context of a given domain'
            with(it.discriminator) {
                propertyName == 'type'
                mapping.and == '#/components/schemas/AndExpression'
                mapping.customAspectAttributeValue == '#/components/schemas/CustomAspectAttributeValueExpression'
                mapping.remove == '#/components/schemas/RemoveExpression'
            }
        }
    }

    def "Domain migration is well-documented"() {
        expect:
        with(getSchema('DomainMigrationStep')) {
            it.description == 'One step in the migration of the domain. A step is a set of removal and/or transform operations described by a set of old and new definitions.'
            it.properties.keySet() ==~ [
                'id',
                'description',
                'oldDefinitions',
                'newDefinitions',
                'interactive'
            ]
            it.required ==~ [
                'id',
                'description',
                'oldDefinitions'
            ]
            with(it.properties.oldDefinitions) {
                it.type == 'array'
                it.description == 'A list of attributes in the old domain that this step handles'
                it.items ==
                        [$ref: '#/components/schemas/DomainSpecificValueLocation']
            }
            with(it.properties.newDefinitions) {
                it.type == 'array'
                it.description == 'An optional list of attributes in the new domain that this step will create. If this is omitted, the values will not be transferred into the new domain.'
                it.items == [$ref: '#/components/schemas/MigrationTransformDefinition']
            }
            with(it.properties.interactive) {
                it.type == 'boolean'
                it.description == 'Whether this migration step needs user interaction'
                it.default == false
            }
        }

        with(getSchema('DomainSpecificValueLocation')) {
            it.description == 'The location of a domain-specific value in an element'
            it.properties.keySet() ==~ ['type']
            it.required ==~ ['type']
            it.discriminator == [
                propertyName: 'type',
                mapping: [customAspectAttribute: '#/components/schemas/CustomAspectAttribute']
            ]
        }

        with(getSchema('MigrationTransformDefinition')) {
            it.description == 'Describes a transform operation to translate a value from the old domain to the new'
            it.properties.keySet() ==~ ['type']
            it.required ==~ ['type']
            it.discriminator == [
                propertyName: 'type',
                mapping: [customAspectAttribute: '#/components/schemas/CustomAspectMigrationTransformDefinition']
            ]
        }

        with(getSchema('CustomAspectMigrationTransformDefinition')) {
            it.required ==~ [
                'elementType',
                'customAspect',
                'attribute',
                'migrationExpression'
            ]
            it.allOf.contains([$ref: '#/components/schemas/MigrationTransformDefinition'])
            with(it.allOf.find{
                it.type == 'object'
            }) {
                it.properties.keySet() ==~ [
                    'elementType',
                    'customAspect',
                    'attribute',
                    'migrationExpression'
                ]
                with(it.properties.elementType) {
                    it.type == 'string'
                    it.enum ==~ ElementType.values().collect{it.singularTerm}
                    it.description == 'The element type'
                }
                with(it.properties.attribute) {
                    it.type == 'string'
                    it.description == 'The attribute in the custom aspect'
                }
                with(it.properties.migrationExpression) {
                    it.description == 'An expression to transform the value from the old domain'
                    it.$ref == '#/components/schemas/VeoExpression'
                }
            }
        }
        with(getSchema('VeoExpression')) {
            it.description == 'Extract a value from an element in the context of a given domain'
        }
    }

    def "parts items are properly described"() {
        expect:
        with(getSchema('FullIncidentDto')) {
            it.properties.parts != null
            with(it.properties.parts) {
                it.type == 'array'
                it.items == [
                    $ref: '#/components/schemas/IdRefIncident',
                    description: '''A reference to an entity's part'''
                ]
            }
        }
    }

    def "RiskValuesDto is well-documented"() {
        expect:
        with(getSchema('RiskValuesDto')) {
            it.description == 'A set of risk values'
            it.properties.keySet() ==~ [
                'probability',
                'impactValues',
                'riskValues'
            ]
            it.properties.probability == [$ref: '#/components/schemas/Probability', description: 'Values describing the probability of this risk occurring']
            it.properties.impactValues == [type: 'array', items: [$ref: '#/components/schemas/Impact'], description: 'Values describing the impacts of this risk in different risk categories']
            it.properties.riskValues == [type: 'array', items: [$ref: '#/components/schemas/DeterminedRisk'], description: 'Values describing the evaluated risk in different categories']
        }
    }

    def "Probability is well-documented"() {
        expect:
        with(getSchema('Probability')) {
            it.description == 'A collection of probability values.'
            it.properties.keySet() ==~ [
                'potentialProbability',
                'specificProbabilityExplanation',
                'specificProbability',
                'effectiveProbability'
            ]
            with(it.properties.potentialProbability) {
                it.type == 'number'
                it.example == 1
                it.description == 'The potential probability derived from the scenario associated with this risk.'
                it.minimum == 0
                it.readOnly == true
            }
            with(it.properties.effectiveProbability) {
                it.type == 'number'
                it.example == 4
                it.description == 'Either the potential probability or the specific probability where the latter takes precedence. A scalar value that matches a valid probability level from a risk-definition.'
                it.minimum == 0
            }
        }
    }

    def "Impact is well-documented"() {
        expect:
        with(getSchema('Impact')) {
            it.description == 'A collection of impact values for a risk category.'
            it.properties.keySet() ==~ [
                'category',
                'potentialImpact',
                'specificImpact',
                'effectiveImpact',
                'specificImpactExplanation'
            ]
            with(it.properties.potentialImpact) {
                it.type == 'number'
                it.example == 3
                it.description == 'The potential impact value derived from the entity associated with this risk. A scalar value that matches a valid impact level from a risk-definition.'
                it.readOnly == true
            }
            with(it.properties.specificImpactExplanation) {
                it.type == 'string'
                it.example == 'While a fire will usually damage a computer in a serious way, our server cases are made out of asbestos.'
                it.description == 'A user-provided explanation for the choice of specific impact.'
                it.maxLength == 65535
            }
        }
    }

    def "DeterminedRisk is well-documented"() {
        expect:
        with(getSchema('DeterminedRisk')) {
            it.description == 'A collection of risk values for a risk category.'
            it.properties.keySet() ==~ [
                'category',
                'inherentRisk',
                'userDefinedResidualRisk',
                'residualRiskExplanation',
                'riskTreatments',
                'riskTreatmentExplanation',
                'residualRisk'
            ]
            with(it.properties.category) {
                it.type == 'string'
                it.example == 'C'
                it.description == 'A scalar value that matches a valid risk category from a risk-definition, such as confidentiality, integrity, availability...'
                it.maxLength == 120
            }
            with(it.properties.userDefinedResidualRisk) {
                it.type == 'number'
                it.example == 3
                it.description == 'The risk that remains after taking controls into account as entered by the user. A scalar value that matches a valid risk level from a risk-definition.'
            }
            with(it.properties.residualRiskExplanation) {
                it.type == 'string'
                it.example == 'Our controls are so good, even our controls are controlled by controls.'
                it.description == '''An explanation for the user's choice of residual risk.'''
                it.maxLength == 65535
            }
            with(it.properties.riskTreatments) {
                it.type == 'array'
                it.uniqueItems == true
                it.description == 'A choice of risk-treatment options as selected by the user.'
                with(it.items) {
                    it.enum == [
                        'RISK_TREATMENT_NONE',
                        'RISK_TREATMENT_AVOIDANCE',
                        'RISK_TREATMENT_ACCEPTANCE',
                        'RISK_TREATMENT_TRANSFER',
                        'RISK_TREATMENT_REDUCTION'
                    ]
                }
            }
        }
    }

    def "TemplateItemAspects is well-documented"() {
        expect:
        with(getSchema('TemplateItemAspects')) {
            it.properties.keySet() ==~ [
                'impactValues',
                'scenarioRiskValues',
                'scopeRiskDefinition'
            ]
            with(it.properties.impactValues) {
                it.type == 'object'
                it.additionalProperties == [$ref: '#/components/schemas/ImpactValues']
            }
            with(it.properties.scenarioRiskValues) {
                it.type == 'object'
                it.additionalProperties == [$ref: '#/components/schemas/PotentialProbability']
            }
            with(it.properties.scopeRiskDefinition) {
                it.type == 'string'
                it.maxLength == 120
            }
        }
    }

    def "IncarnateTemplateItemDescriptionDtoCatalogItemDomainBase is well-documented"() {
        expect:
        with(getSchema('IncarnateTemplateItemDescriptionDtoCatalogItemDomainBase')) {
            it.description == 'Describes the incarnation parameters of one template item.'
            it.properties.keySet() ==~ [
                'item',
                'references'
            ]
            it.properties.item == [
                $ref: '#/components/schemas/IdRefTemplateItem',
                title: 'Reference the template item to be incarnated.'
            ]
            with(it.properties.references) {
                it.type == 'array'
                it.title == 'A list of references this element needs to set.'
                it.items == [$ref: '#/components/schemas/TailoringReferenceParameterDto']
            }
        }
    }

    def "TailoringReferenceParameterDto is well-documented"() {
        expect:
        with(getSchema('TailoringReferenceParameterDto')) {
            it.description == 'Describes a reference of this element. It describes a link feature in the catalogItem which will be applied when the Catalogitem is incarnated. The referencedCatalogable needs to be changed to link an actual element. '
            it.properties.keySet() ==~ [
                'id',
                'referencedElement',
                'referenceKey',
                'referenceType'
            ]
            it.properties.referencedElement == [
                $ref: '#/components/schemas/IdRefTailoringReferenceParameterReferencedElement',
                description: 'The actual reference to an existing element in the unit(it may be set or left like it is), or NULL when this reference should be resolved internally.'
            ]
            it.properties.referenceType == [
                type : 'string',
                description: 'The type of the Tailoringreference.',
                enum : [
                    'OMIT',
                    'LINK',
                    'LINK_EXTERNAL',
                    'COPY',
                    'COPY_ALWAYS',
                    'PART',
                    'COMPOSITE',
                    'RISK',
                    'SCOPE',
                    'MEMBER',
                    'CONTROL_IMPLEMENTATION',
                    'REQUIREMENT_IMPLEMENTATION'
                ],
                example: 'LINK or LINK_EXTERNAL',
                readOnly: true
            ]
        }
    }

    def "FullUnitDto is well-documented"() {
        expect:
        with(getSchema('FullUnitDto')) {
            it.properties.keySet() ==~ [
                'id',
                'name',
                'description',
                'abbreviation',
                'domains',
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                '_self',
            ]
            with(it.properties.domains) {
                it.type == 'array'
                it.items == [$ref: '#/components/schemas/DomainBaseIdRefDomain']
                it.uniqueItems == true
            }
        }
    }

    def "UnitDumpDto is well-documented"() {
        expect:
        with(getSchema('UnitDumpDto')) {
            it.properties.keySet() ==~ [
                'unit',
                'domains',
                'elements',
                'risks'
            ]
            it.properties.elements == [type: 'array', items: [$ref: '#/components/schemas/AbstractElementDto'], uniqueItems: true]
            it.properties.risks == [
                type: 'array',
                items: [$ref: '#/components/schemas/AbstractRiskDto'],
                uniqueItems: true]
        }
    }

    def "AbstractElementDto is well-documented"() {
        expect:
        with(getSchema('AbstractElementDto')) {

            it.oneOf ==~ [
                [$ref: '#/components/schemas/FullAssetDto'],
                [$ref: '#/components/schemas/FullControlDto'],
                [$ref: '#/components/schemas/FullDocumentDto'],
                [$ref: '#/components/schemas/FullIncidentDto'],
                [$ref: '#/components/schemas/FullPersonDto'],
                [$ref: '#/components/schemas/FullProcessDto'],
                [$ref: '#/components/schemas/FullScenarioDto'],
                [$ref: '#/components/schemas/FullScopeDto']
            ]
        }
    }

    def "FullElementInDomainDto is well-documented"() {
        expect:
        with(getSchema('FullElementInDomainDto')) {

            it.oneOf ==~ [
                [$ref: '#/components/schemas/FullAssetInDomainDto'],
                [$ref: '#/components/schemas/FullControlInDomainDto'],
                [$ref: '#/components/schemas/FullDocumentInDomainDto'],
                [$ref: '#/components/schemas/FullIncidentInDomainDto'],
                [$ref: '#/components/schemas/FullPersonInDomainDto'],
                [$ref: '#/components/schemas/FullProcessInDomainDto'],
                [$ref: '#/components/schemas/FullScenarioInDomainDto'],
                [$ref: '#/components/schemas/FullScopeInDomainDto']
            ]
        }
    }

    def "PageDtoFullScopeDto is well-documented"() {
        expect:
        with(getSchema('PageDtoFullScopeDto')) {

            it.properties.keySet() ==~ [
                'items',
                'page',
                'totalItemCount',
                'pageCount'
            ]
            it.properties.items == [type: 'array', items: [$ref: '#/components/schemas/FullScopeDto']]
        }
    }

    def "FullAssetDto is mapped correctly"() {
        expect:
        with(getSchema('FullAssetDto')) {
            it.properties.domains == [
                type: 'object',
                additionalProperties: ['$ref' : "#/components/schemas/AssetDomainAssociationDto"],
                description: '''Details about this element's association with domains. Domain ID is key, association object is value.'''
            ]
            it.properties.links == [
                type: 'object',
                additionalProperties: [
                    type: 'array',
                    items: [$ref: '#/components/schemas/CustomLinkDto']
                ],
                description: 'The links for the asset.']
        }
    }

    def "FullProcessDto is mapped correctly"() {
        expect:
        with(getSchema('FullProcessDto')) {
            it.properties.domains == [
                type: 'object',
                additionalProperties: ['$ref' : "#/components/schemas/ProcessDomainAssociationDto"],
                description: '''Details about this element's association with domains. Domain ID is key, association object is value.'''
            ]
            it.properties.links == [
                type: 'object',
                additionalProperties: [
                    type: 'array',
                    items: [$ref: '#/components/schemas/CustomLinkDto']
                ],
                description: 'The links for the process.']
        }
    }

    def "FullScopeDto is mapped correctly"() {
        expect:
        with(getSchema('FullScopeDto')) {
            it.properties.domains == [
                type: 'object',
                additionalProperties: ['$ref' : "#/components/schemas/ScopeDomainAssociationDto"],
                description: '''Details about this element's association with domains. Domain ID is key, association object is value.'''
            ]
            it.properties.links == [
                type: 'object',
                additionalProperties: [
                    type: 'array',
                    items: [$ref: '#/components/schemas/CustomLinkDto']
                ],
                description: 'Custom relations which do not affect the behavior.',
                title: 'CustomLink'
            ]
            it.properties.owner == [$ref: '#/components/schemas/OwnerReference']
            it.properties.controlImplementations == [
                type: 'array',
                items: [$ref: '#/components/schemas/ControlImplementationDto'],
                uniqueItems: true
            ]
        }
    }

    def "OwnerReference is well-documented"() {
        expect:
        with(getSchema('OwnerReference')) {
            it.description == '''A reference to the unit containing this entity.'''
            with(it.properties.displayName) {
                description == 'A friendly human readable title of the referenced unit.'
                example == 'My Unit'
            }
            with(it.properties.targetUri) {
                description == 'The resource URL of the referenced unit.'
                example == 'http://<api.veo.example>/veo/units/<00000000-0000-0000-0000-000000000000>'
                format == 'uri'
            }
            it.required == ['targetUri']
        }
    }

    def "FullScenarioDto is mapped correctly"() {
        expect:
        with(getSchema('FullScenarioDto')) {
            it.properties.domains == [
                type: 'object',
                additionalProperties: ['$ref' : "#/components/schemas/ScenarioDomainAssociationDto"],
                description: '''Details about this element's association with domains. Domain ID is key, association object is value.'''
            ]
            it.properties.links == [
                type: 'object',
                additionalProperties: [
                    type: 'array',
                    items: [$ref: '#/components/schemas/CustomLinkDto']
                ],
                description: 'The links for the scenario.'
            ]
            it.properties.parts == [
                type: 'array',
                items: [
                    $ref: '#/components/schemas/IdRefScenario',
                    description: '''A reference to an entity's part'''
                ],
                uniqueItems: true
            ]
        }
    }

    def "CustomLinkDto is mapped correctly"() {
        expect:
        with(getSchema('CustomLinkDto')) {
            it.properties.keySet() ==~ [
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'domains',
                'attributes',
                'target'
            ]
            it.properties.domains == [
                type: 'array',
                items: [$ref: '#/components/schemas/DomainBaseIdRefDomain'],
                uniqueItems: true
            ]
            it.properties.target == [
                $ref: '#/components/schemas/IdRefElement',
                description: '''The custom link's target'''
            ]
            it.properties.attributes == [
                type: 'object',
                additionalProperties: [:],
                description: 'The properties of the element described by the schema of the type attribute.']
            it.required == ['target']
        }
    }

    def "IdRefElement is mapped correctly"() {
        expect:
        with(getSchema('IdRefElement')) {
            it.properties.keySet() ==~ [
                'displayName',
                'name',
                'id',
                'targetUri',
                'abbreviation',
                'designator',
                'type'
            ]
            it.properties.targetUri == [
                type       : 'string',
                format     : 'uri',
                description: 'The resource URL of the referenced entity.',
                example    : 'http://<api.veo.example>/veo/<entitytype>/<00000000-0000-0000-0000-000000000000>',
                maxLength  : 255,
                minLength  : 1
            ]
            it.properties.type == [
                type: 'string',
                readOnly: true
            ]
            it.properties.designator == [
                type: 'string',
                readOnly: true,
                deprecated: true
            ]
            it.properties.displayName == [
                type       : 'string',
                description: 'A friendly human readable title of the referenced entity.',
                example    : 'Example title',
                readOnly   : true
            ]
            it.required == ['targetUri']
        }
    }

    def "DomainBaseIdRefDomain is well-documented"() {
        expect:
        with(getSchema('DomainBaseIdRefDomain')) {
            it.properties.keySet() ==~ [
                'targetUri',
                'id',
                'name',
                'displayName',
                'abbreviation',
                'translations',
                'type',
                'templateVersion',
            ]
            it.properties.id == [
                type: "string",
                format: "uuid",
                readOnly: true,
            ]
            it.properties.name == [
                type: "string",
                readOnly: true,
            ]
            it.properties.abbreviation == [
                type: "string",
                readOnly: true,
            ]
            it.properties.type == [
                type: "string",
                readOnly: true,
            ]
            it.properties.translations == [
                type: "object",
                additionalProperties: [
                    $ref: "#/components/schemas/NameAbbreviationAndDescription"
                ],
                readOnly: true,
            ]
            it.properties.templateVersion == [
                type: "string",
                readOnly: true,
            ]
            it.properties.displayName == [
                type       : 'string',
                description: 'A friendly human readable title of the referenced entity.',
                example    : 'Example title',
                readOnly   : true
            ]
            it.properties.targetUri == [
                type       : 'string',
                format     : 'uri',
                description: 'The resource URL of the referenced entity.',
                example    : 'http://<api.veo.example>/veo/<entitytype>/<00000000-0000-0000-0000-000000000000>',
                maxLength  : 255,
                minLength  : 1
            ]
            it.required == ['targetUri']
        }
    }

    def "AssetDomainAssociationDto is well-documented"() {
        expect:
        with(getSchema('AssetDomainAssociationDto')) {
            it.properties.riskValues == [
                type: 'object',
                additionalProperties : ['$ref' : "#/components/schemas/ImpactValuesDto"],
                description: 'Key is risk definition ID, value contains impact values in the context of that risk definition.'
            ]

            // TODO #2542 in the legacy DTO schema, the property list must remain the same. But in the new DTO schema, 'customAspects' and
            //  'links' must also be present
            it.properties.keySet() ==~ [
                'subType',
                'status',
                'decisionResults',
                'appliedCatalogItem',
                'riskValues'
            ]
            it.properties.appliedCatalogItem == [$ref: '#/components/schemas/SymIdRefCatalogItemDomainBase']
        }
    }

    def "ProcessDomainAssociationDto is well-documented"() {
        expect:
        with(getSchema('ProcessDomainAssociationDto')) {
            it.properties.riskValues == [
                type: 'object',
                additionalProperties : ['$ref' : "#/components/schemas/ImpactValuesDto"],
                description: 'Key is risk definition ID, value contains impact values in the context of that risk definition.'
            ]

            // TODO #2542 in the legacy DTO schema, the property list must remain the same. But in the new DTO schema, 'customAspects' and
            //  'links' must also be present
            it.properties.keySet() ==~ [
                'subType',
                'status',
                'appliedCatalogItem',
                'decisionResults',
                'riskValues',
            ]
        }
    }

    def "ScopeDomainAssociationDto is well-documented"() {
        expect:
        with(getSchema('ScopeDomainAssociationDto')) {
            it.properties.riskValues == [
                type: 'object',
                additionalProperties : ['$ref' : "#/components/schemas/ImpactValuesDto"],
                description: 'Key is risk definition ID, value contains impact values in the context of that risk definition.'
            ]
            it.properties.decisionResults == [
                type: 'object',
                additionalProperties: [$ref: '#/components/schemas/DecisionResult'],
                description: 'Results of all decisions concerning this element within this domain. Key is decision key, value is results.',
                readOnly: true
            ]

            // TODO #2542 in the legacy DTO schema, the property list must remain the same. But in the new DTO schema, 'customAspects' and
            //  'links' must also be present
            it.properties.keySet() ==~ [
                'subType',
                'status',
                'appliedCatalogItem',
                'decisionResults',
                'riskDefinition',
                'riskValues',
            ]
        }
    }

    def "Decision is well-documented"() {
        expect:
        with(getSchema('Decision')) {
            it.properties.keySet() ==~ [
                'type',
                'name',
                'elementType',
                'elementSubType',
                'sortKey',
            ]
            it.properties.elementType == [
                type: 'string',
                enum : [
                    'asset',
                    'control',
                    'document',
                    'incident',
                    'person',
                    'process',
                    'scenario',
                    'scope'
                ]
            ]
            it.required ==~ [
                'type',
                'elementSubType',
                'elementType',
                'name',
            ]
            it.discriminator == [
                propertyName: 'type',
                mapping     : [
                    expressive: '#/components/schemas/ExpressiveDecision',
                    firstHitPolicy: '#/components/schemas/FirstHitPolicyDecision',
                ]
            ]
        }
    }

    def "ExpressiveDecision is well-documented"() {
        expect:
        with(getSchema('ExpressiveDecision')) {
            it.description.contains "expression"
            it.allOf.size() == 2
            it.allOf[0] == [$ref: "#/components/schemas/Decision"]
            with(it.allOf[1]) {
                it.properties.keySet() ==~ [
                    'expression',
                ]
                it.properties.expression == [
                    description: "Determines the result value of the decision - must yield a primitive value. Must not reference the containing decision (no circles allowed).",
                    $ref: '#/components/schemas/VeoExpression',
                ]
            }
            it.required ==~ [
                'elementSubType',
                'elementType',
                'name',
                'expression',
            ]
        }
    }

    def "FirstHitPolicyDecision is well-documented"() {
        expect:
        with(getSchema('FirstHitPolicyDecision')) {
            it.description.contains "first hit policy"
            it.allOf.size() == 2
            it.allOf[0] == [$ref: "#/components/schemas/Decision"]
            with(it.allOf[1]) {
                it.properties.keySet() ==~ [
                    'rules',
                    'defaultResultValue'
                ]
                it.properties.rules == [
                    type : 'array',
                    description: "Rules ordered by priority (descending)",
                    items: [
                        $ref: '#/components/schemas/Rule'
                    ]
                ]
                it.properties.defaultResultValue == [
                    type: 'boolean',
                    description: "The decision result value in the case that none of the rules apply (can be null)",
                ]
            }
            it.required ==~ [
                'elementSubType',
                'elementType',
                'name',
                'rules'
            ]
        }
    }

    def "Rule is well-documented"() {
        expect:
        with(getSchema('Rule')) {
            it.properties.keySet() ==~ [
                'output',
                'description',
                'conditions'
            ]
            it.properties.output == [
                type: 'boolean'
            ]
            it.properties.description == [
                type: 'object',
                additionalProperties: [
                    type: 'string'
                ]
            ]
            it.properties.conditions == [
                type: 'array',
                items: [
                    $ref: '#/components/schemas/Condition'
                ]
            ]
            it.required ==~ [
                'conditions',
            ]
        }
    }

    def "Condition is well-documented"() {
        expect:
        with(getSchema('Condition')) {
            it.properties.keySet() ==~ [
                'inputProvider',
                'inputMatcher'
            ]
            it.properties.inputProvider == [
                $ref: '#/components/schemas/VeoExpression'
            ]
            it.properties.inputMatcher == [$ref: '#/components/schemas/InputMatcher']
            it.required ==~ [
                'inputProvider',
                'inputMatcher'
            ]
        }
    }

    def "InputMatcher is well-documented"() {
        expect:
        with(getSchema('InputMatcher')) {
            it.properties.keySet() ==~ [
                'type'
            ]
            it.discriminator == [
                propertyName: 'type',
                mapping: [
                    equals: '#/components/schemas/EqualsMatcher',
                    greaterThan: '#/components/schemas/GreaterThanMatcher',
                    isNull: '#/components/schemas/IsNullMatcher'
                ]
            ]
        }
    }

    def "TaskConfiguration is well-documented"() {
        expect:
        with(getSchema('TaskConfiguration')) {
            it.description == 'Defines how tasks are managed in the domain'
            it.properties.keySet() ==~ [
                'inspectionTaskTemplates'
            ]
            it.required ==~ [
                'inspectionTaskTemplates'
            ]
            with(it.properties.inspectionTaskTemplates) {
                description == 'Determines how tasks are generated for specific inspections - keys are inspection IDs.'
                type == 'object'
                additionalProperties['$ref'] == '#/components/schemas/InspectionTaskTemplate'
            }
        }
        with(getSchema('InspectionTaskTemplate')) {
            it.properties.keySet() ==~ [
                'summary',
                'responsibilityLink',
            ]
            it.required ==~ [
                'summary',
                'responsibilityLink'
            ]
            with(it.properties.summary) {
                description == 'Brief task description'
                type == 'object'
                additionalProperties.type == 'string'
                example == [en: 'Revise potential impact.']
            }
            with(it.properties.responsibilityLink) {
                description == 'A custom link ID - the responsibility link type must target persons and is used to determine the person responsible for an inspection task.'
                type == 'string'
            }
        }
    }

    def "DecisionResult is well-documented"() {
        expect:
        with(getSchema('DecisionResult')) {

            it.properties.decisiveRule == [
                type: ['integer', 'null'],
                description: '''Decision rule that matched first and therefore determined the result value. Can be null if none of the rules matched.''',
                format: 'int32'
            ]
            it.properties.agreeingRules == [
                type: 'array',
                description: 'All matching decision rules that support the final result value. They matched and have output values that are identical to what became the final result value of the decision.',
                items: [
                    type: 'integer',
                    description: '''Index of a rule in a decision's rules list''',
                    format: 'int32'
                ]
            ]
        }
    }

    def "ImpactValuesDto is well-documented"() {
        expect:
        with(getSchema('ImpactValuesDto')) {

            with(properties) {
                with(potentialImpacts) {
                    type == "object"
                    description == "Potential impacts for a set of risk categories. These are specific values entered by the user directly."
                    example == [C: 2, I: 3]
                }
                with(potentialImpactsCalculated) {
                    type == "object"
                    description == "Potential impacts for a set of risk categories. These are calculated values based on the high water mark."
                }
                with(potentialImpactsEffective) {
                    type == "object"
                    description == "Potential impacts for a set of risk categories. These are either the specific or the calculated values."
                }
                with(potentialImpactReasons) {
                    type == "object"
                    description == "The reason for the chosen user-defined potential impact in each category."
                }
                with(potentialImpactExplanations) {
                    type == "object"
                    description == "An optional explanation for the user-entered specific potential impact."
                }
            }
        }
    }

    def "ScenarioDomainAssociationDto is well-documented"() {
        expect:
        with(getSchema('ScenarioDomainAssociationDto')) {
            it.properties.riskValues.additionalProperties.'$ref' == "#/components/schemas/ScenarioRiskValuesDto"

            // TODO #2542 in the legacy DTO schema, the property list must remain the same. But in the new DTO schema, 'customAspects' and
            //  'links' must also be present
            it.properties.keySet() ==~ [
                'subType',
                'status',
                'appliedCatalogItem',
                'decisionResults',
                'riskValues',
            ]
        }
    }

    def "ScenarioRiskValuesDto is well-documented"() {
        expect:
        with(getSchema('ScenarioRiskValuesDto')) {
            it.properties.potentialProbability.type == "number"
        }
    }

    def "FullControlInDomainDto is well-documented"() {
        expect:
        with(getSchema('FullControlInDomainDto')) {
            it.properties.keySet() ==~ [
                'id',
                'name',
                'abbreviation',
                'description',
                'designator',
                'subType',
                'status',
                'type',
                'owner',
                'appliedCatalogItem',
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'customAspects',
                'links',
                'parts',
                'decisionResults',
                '_self'
            ]
            it.properties.appliedCatalogItem == [
                $ref: '#/components/schemas/SymIdRefCatalogItemDomainBase',
                description: 'A reference to the catalog item that this element was created from, if applicable'
            ]
            it.properties.parts == [
                type: 'array',
                description: 'Elements contained in this composite element',
                items: [
                    $ref: '#/components/schemas/ElementInDomainIdRef'
                ],
                uniqueItems: true
            ]
        }
    }

    def "SymIdRefCatalogItemDomainBase is well-documented"() {
        expect:
        with(getSchema('SymIdRefCatalogItemDomainBase')) {
            it.properties.keySet() ==~ [
                'id',
                'name',
                'displayName',
                'abbreviation',
                'type',
                'namespaceId',
                'targetUri'
            ]
        }
    }

    def "ControlImplementationConfiguration is well-documented"() {
        expect:
        with(getSchema('ControlImplementationConfiguration')) {
            it.properties.keySet() ==~ [
                'complianceControlSubTypes',
                'mitigationControlSubType'
            ]
            it.required == null
        }
    }

    def "RequirementImplementationDto is well-documented"() {
        expect:
        with(getSchema('RequirementImplementationDto')) {
            it.properties.keySet() ==~ [
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'origin',
                'control',
                'responsible',
                'status',
                'implementationStatement',
                'origination',
                'implementationUntil',
                'cost',
                'implementationDate',
                'document',
                'lastRevisionDate',
                'lastRevisionBy',
                'nextRevisionDate',
                'nextRevisionBy',
                'implementedBy',
                '_self'
            ]
            it.required == ['origination']
            it.properties.implementationStatement == [
                type: 'string',
                minLength: 1,
                maxLength: 65535
            ]
            it.properties.cost == [
                type: 'integer',
                format: 'int32',
                minimum: 0
            ]
            it.properties.document == [$ref: '#/components/schemas/IdRefDocument']
            it.properties.lastRevisionBy == [$ref: '#/components/schemas/IdRefPerson']
            it.properties.lastRevisionDate == [
                type: 'string',
                format: 'date'
            ]
        }
    }

    def "RiskValue is well-documented"() {
        expect:
        with(getSchema('RiskValue')) {
            it.properties.keySet() ==~ [
                'ordinalValue',
                'htmlColor',
                'translations',
                'symbolicRisk'
            ]
            it.required ==~ [
                'translations',
                'symbolicRisk'
            ]
            it.properties.htmlColor == [
                type: 'string',
                pattern: '#[0-9a-fA-F]{6}'
            ]
        }
    }

    def "ProbabilityLevel is well-documented"() {
        expect:
        with(getSchema('ProbabilityLevel')) {
            it.properties.keySet() ==~ [
                'ordinalValue',
                'htmlColor',
                'translations'
            ]
            it.required ==~ [
                'translations'
            ]
            it.properties.htmlColor == [
                type   : 'string',
                pattern: '#[0-9a-fA-F]{6}'
            ]
        }
    }

    def "CategoryLevel is well-documented"() {
        expect:
        with(getSchema('CategoryLevel')) {
            it.properties.keySet() ==~ [
                'ordinalValue',
                'htmlColor',
                'translations'
            ]
            it.required ==~ [
                'translations'
            ]
            it.properties.htmlColor == [
                type: 'string',
                pattern: '#[0-9a-fA-F]{6}'
            ]
        }
    }

    def "SystemMessageDto is well-documented"() {
        expect:
        with(getSchema('SystemMessageDto')) {
            it.properties.keySet() ==~ [
                'id',
                'message',
                'createdAt',
                'publication',
                'effective',
                'level',
                'tags'
            ]
            it.required == ['level']
            it.properties.tags == [
                type       : 'array',
                items      : [type: 'string'],
                uniqueItems: true
            ]
        }
    }

    def "CreateDomainDto is well-documented"() {
        expect:
        with(getSchema('CreateDomainDto')) {
            it.properties.keySet() ==~ [
                'name',
                'authority',
                'translations'
            ]
            it.required ==~ ['name', 'authority']
            it.properties.name == [
                maxLength  : 255,
                minLength  : 1,
                type       : 'string',
                description: 'Domain name / standard',
                example    : 'Data protection'
            ]
            it.properties.translations == [
                type     : 'object',
                additionalProperties: [$ref: '#/components/schemas/NameAbbreviationAndDescription']
            ]
        }
    }

    def "ExportDomainDto is well-documented"() {
        expect:
        with(getSchema('ExportDomainDto')) {
            it.properties.keySet() ==~ [
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'name',
                'abbreviation',
                'description',
                'authority',
                'templateVersion',
                'riskDefinitions',
                'elementTypeDefinitions',
                'decisions',
                'id',
                'catalogItems',
                'inspections',
                'incarnationConfiguration',
                'taskConfiguration',
                'domainMigrationDefinition',
                'profiles_v2',
                'controlImplementationConfiguration',
                'translations',
                '_self'
            ]
            it.required == [
                'authority',
                'name',
                'templateVersion'
            ]
            it.properties.abbreviation == [
                maxLength  : 255,
                minLength  : 0,
                type       : 'string',
                description: 'The abbreviation for the DomainTemplate.',
                example    : 'DSGVO',
                deprecated : true
            ]
            it.properties.description == [
                maxLength  : 65535,
                minLength  : 0,
                type       : 'string',
                description: 'The description for the DomainTemplate.',
                deprecated : true
            ]
            it.properties.translations == [
                type     : 'object',
                additionalProperties: [$ref: '#/components/schemas/NameAbbreviationAndDescription']
            ]
        }
    }

    def "FullDomainDto is well-documented"() {
        expect:
        with(getSchema('FullDomainDto')) {
            it.properties.keySet() ==~ [
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'name',
                'abbreviation',
                'description',
                'authority',
                'templateVersion',
                'riskDefinitions',
                'domainTemplate',
                'elementTypeDefinitions',
                'decisions',
                'id',
                'controlImplementationConfiguration',
                'translations',
                '_self'
            ]
            it.required ==~ [
                'authority',
                'elementTypeDefinitions',
                'name',
                'templateVersion'
            ]
            it.properties.translations == [
                type     : 'object',
                additionalProperties: [$ref: '#/components/schemas/NameAbbreviationAndDescription']
            ]
        }
    }

    def "ExportDomainTemplateDto is well-documented"() {
        expect:
        with(getSchema('ExportDomainTemplateDto')) {
            it.properties.keySet() ==~ [
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'name',
                'abbreviation',
                'description',
                'authority',
                'templateVersion',
                'riskDefinitions',
                'elementTypeDefinitions',
                'decisions',
                'id',
                'catalogItems',
                'inspections',
                'incarnationConfiguration',
                'taskConfiguration',
                'domainMigrationDefinition',
                'profiles_v2',
                'controlImplementationConfiguration',
                'translations',
                '_self'
            ]
            it.required == [
                'authority',
                'name',
                'templateVersion'
            ]
            it.properties.translations == [
                type     : 'object',
                additionalProperties: [$ref: '#/components/schemas/NameAbbreviationAndDescription']
            ]
        }
    }

    def "DomainTemplateMetadataDto is well-documented"() {
        expect:
        with(getSchema('DomainTemplateMetadataDto')) {
            it.properties.keySet() ==~ [
                'id',
                'name',
                'createdAt',
                'templateVersion',
                'translations',
                '_self'
            ]
            it.required == ['templateVersion']
            it.properties.translations == [
                type     : 'object',
                additionalProperties: [$ref: '#/components/schemas/NameAbbreviationAndDescription']
            ]
        }
    }

    def "DomainMetadataDto is well-documented"() {
        expect:
        with(getSchema('DomainMetadataDto')) {
            it.properties.keySet() ==~ [
                'name',
                'authority',
                'createdAt',
                'templateVersion',
                'translations'
            ]
            it.required ==~ ['name', 'templateVersion']
            it.properties.name == [
                type       : 'string',
                description: 'The name / standard for the Domain.',
                example    : 'ISO 27001',
                readOnly   : true
            ]
            it.properties.translations == [
                type     : 'object',
                additionalProperties: [$ref: '#/components/schemas/NameAbbreviationAndDescription'],
                description: 'The translations for the domain.'
            ]
        }
    }

    def "ControlImplementationDto is well-documented"() {
        expect:
        with(getSchema('ControlImplementationDto')) {
            it.properties.keySet() ==~ [
                'control',
                'implementationStatus',
                'description',
                'responsible',
                'owner',
                'domains',
                '_requirementImplementations'
            ]
            it.required ==~ ['control']
            it.properties.control == [$ref: '#/components/schemas/IdRefControl']
            it.properties.domains == [
                type: 'object',
                additionalProperties: [$ref: '#/components/schemas/ControlImplementationDomainAssociationDto']
            ]
            it.properties._requirementImplementations == [
                type: 'string',
                readOnly: true
            ]
        }
    }

    def "ControlImplementationDomainAssociationDto is well-documented"() {
        expect:
        with(getSchema('ControlImplementationDomainAssociationDto')) {
            description == 'Domain-specific values for a control implementation'
            it.properties.keySet() ==~ [
                'customAspects'
            ]
            it.properties.customAspects == [
                type: 'object',
                additionalProperties: [
                    type: 'object',
                    additionalProperties: [:]
                ]
            ]
        }
    }

    def "FullScopeInDomainDto is well-documented"() {
        expect:
        with(getSchema('FullScopeInDomainDto')) {
            it.properties.keySet() ==~ [
                'id',
                'name',
                'abbreviation',
                'description',
                'designator',
                'subType',
                'status',
                'type',
                'owner',
                'appliedCatalogItem',
                'createdAt',
                'createdBy',
                'updatedAt',
                'updatedBy',
                'customAspects',
                'links',
                'members',
                'decisionResults',
                'controlImplementations',
                'riskDefinition',
                'riskValues',
                '_self'
            ]
            it.properties.members == [
                type: 'array',
                items: [
                    $ref: '#/components/schemas/ElementInDomainIdRef'
                ],
                uniqueItems: true
            ]
            it.properties.controlImplementations == [
                type: 'array',
                items: [
                    $ref: '#/components/schemas/ControlImplementationInDomainDto'
                ],
                uniqueItems: true
            ]
        }
    }

    def "ControlImplementationInDomainDto is well-documented"() {
        expect:
        with(getSchema('ControlImplementationInDomainDto')) {
            it.properties.keySet() ==~ [
                'control',
                'implementationStatus',
                'description',
                'responsible',
                'owner',
                'customAspects',
                '_requirementImplementations'
            ]
            it.required ==~ ['control']
            it.properties.control == [$ref: '#/components/schemas/ElementInDomainIdRef']
            it.properties.customAspects == [
                type: 'object',
                additionalProperties: [
                    type: 'object',
                    additionalProperties: [:]
                ],
                description: 'Custom aspects for this control implementation']
            it.properties._requirementImplementations == [
                type: 'string',
                readOnly: true
            ]
        }
    }

    def "NameAbbreviationAndDescription is well-documented"() {
        expect:
        with(getSchema('NameAbbreviationAndDescription')) {
            it.properties.keySet() ==~ [
                'name',
                'abbreviation',
                'description'
            ]
            it.required == ['name']
        }
    }

    def "no unhelpful future schema for #response.method #response.path (#response.responseCode)"() {
        expect:
        !(response.schema.properties.keySet() ==~ ["done", "cancelled"])

        where:
        response << getResponses().findAll {
            it.schema != null && it.schema.properties != null
        }
    }

    def getResponses() {
        parsedApiDocs.paths.collectMany { path ->
            path.value.entrySet().collectMany { endpoint ->
                endpoint.value.responses.collect { response ->
                    def rawSchema = response.value.content?.entrySet()?.first()?.value?.schema
                    [
                        path: path.key,
                        method: endpoint.key,
                        responseCode: response.key,
                        schema: rawSchema?.$ref?.split("/")?.last()?.with {
                            getSchema(it)
                        } ?: rawSchema
                    ]
                }
            }
        }
    }

    def "risk definition translations are well-documented"() {
        given:
        def schemas = parsedApiDocs.components.schemas

        expect: "nameable translations to be documented"
        with(schemas.RiskValue) {
            properties.translations == [
                type: 'object',
                additionalProperties: [$ref : '#/components/schemas/NameAbbreviationAndDescription'],
            ]
        }
        with(schemas.ProbabilityDefinition) {
            properties.translations == [
                type: 'object',
                additionalProperties: [$ref : '#/components/schemas/NameAbbreviationAndDescription'],
            ]
        }
        with(schemas.ImplementationStateDefinition) {
            properties.translations == [
                type: 'object',
                additionalProperties: [$ref : '#/components/schemas/NameAbbreviationAndDescription'],
            ]
        }
        with(schemas.CategoryDefinition) {
            properties.translations == [
                type: 'object',
                additionalProperties: [$ref : '#/components/schemas/NameAbbreviationAndDescription'],
            ]
        }
        with(schemas.NameAbbreviationAndDescription) {
            properties.keySet() ==~ [
                'name',
                'abbreviation',
                'description'
            ]
        }

        and: "risk method translations to be documented"
        with(schemas.RiskMethod) {
            properties.translations == [
                type: 'object',
                additionalProperties: [$ref : '#/components/schemas/ImpactMethodAndDescription'],
            ]
        }
        with(schemas.ImpactMethodAndDescription) {
            properties.keySet() ==~ ['impactMethod', 'description']
        }
    }

    def "elementType property in #entry.key is sufficiently documented"() {
        expect:
        with(entry.value.properties.elementType) {
            it.enum ==~ [
                'asset',
                'control',
                'document',
                'incident',
                'person',
                'process',
                'scenario',
                'scope'
            ]
            !it.containsKey('minLength')
            !it.containsKey('maxLength')
            !it.containsKey('example')
        }

        where:
        entry << parsedApiDocs.components.schemas.entrySet().findAll {
            it.value.properties?.containsKey('elementType')
        }
    }

    def "discriminator & oneOf are consistent for #entry.key"() {
        expect:
        def oneOfEntries = (entry.value.oneOf ?: [])*.$ref
        def discriminatorMappings = entry.value.discriminator?.mapping?.values().toUnique() ?: []
        discriminatorMappings ==~ oneOfEntries

        where:
        entry << parsedApiDocs.components.schemas.entrySet().findAll {
            it.value.containsKey('oneOf')
        }
    }

    def "element type parameters for #item.method #item.path are sufficiently documented"() {
        expect:
        item.spec.parameters.findAll{it.name == 'elementType'}.each {
            def schema = it.schema
            if(schema.type == 'array') {
                schema = schema.items
            }
            with(schema) {
                it.enum ==~ [
                    'asset',
                    'control',
                    'document',
                    'incident',
                    'person',
                    'process',
                    'scenario',
                    'scope'
                ]
                !it.containsKey('minLength')
                !it.containsKey('maxLength')
                !it.containsKey('example')
            }
        }

        where:
        item << parsedApiDocs.paths.entrySet().collectMany { pathEntry->
            pathEntry.value.entrySet().collect{
                [path: pathEntry.key, method: it.key, spec: it.value]
            }
        }.findAll {
            it.spec.parameters.find{
                it.name == 'elementType'
            } != null
        }
    }

    def "TaskDto schema is complete"() {
        given:
        def taskTypes = enumJsonValues(TaskType)

        expect:
        with(getSchema('TaskDto')) {
            it.description.startsWith("EXPERIMENTAL")
            it.readOnly
            it.discriminator.mapping.keySet() ==~ taskTypes
            it.discriminator == [
                propertyName: 'type',
                mapping: [
                    'requirement-implementation': '#/components/schemas/RequirementImplementationTaskDto',
                    'requirement-implementation-revision': '#/components/schemas/RequirementImplementationTaskDto',
                    'inspection-finding': '#/components/schemas/InspectionFindingTaskDto',
                ]
            ]
            it.properties.keySet() ==~ ['type', 'element', 'assignee']
            it.properties.type.type == 'string'
            it.properties.type.enum == taskTypes
            it.properties.element == [
                $ref: '#/components/schemas/ElementInDomainIdRef'
            ]
            it.properties.assignee == [
                $ref: '#/components/schemas/ElementInDomainIdRef'
            ]
            it.required ==~ ['type', 'element']
        }
    }

    def "RequirementImplementationTaskDto schema is complete"() {
        expect:
        with(getSchema('RequirementImplementationTaskDto')) {
            it.allOf.size() == 2
            it.allOf[0] == [$ref: '#/components/schemas/TaskDto']
            with(it.allOf[1]) {
                it.properties.keySet() ==~ [
                    'requirementImplementation',
                    'deadline',
                ]
                it.properties.deadline == [
                    type: 'string',
                    format: 'date',
                ]
                it.properties.requirementImplementation == [
                    $ref: '#/components/schemas/RequirementImplementationDto'
                ]
            }
        }
    }

    def "InspectionFindingTaskDto schema is complete"() {
        expect:
        with(getSchema('InspectionFindingTaskDto')) {
            it.allOf.size() == 2
            it.allOf[0] == [$ref: '#/components/schemas/TaskDto']
            with(it.allOf[1]) {
                it.properties.keySet() ==~ [
                    'severity',
                    'summary',
                ]
                it.properties.severity == [
                    type: 'string',
                    enum: ['HINT', 'WARNING', 'ERROR'],
                ]
                it.properties.summary == [
                    type: 'object',
                    additionalProperties: [
                        type: 'string'
                    ]
                ]
            }
        }
    }

    def "endpoint documentation is correct for GET /domains/{domainId}/tasks"() {
        given:
        def endPointInfo = parsedApiDocs.paths["/domains/{domainId}/tasks"].get

        expect:
        endPointInfo.summary == "EXPERIMENTAL API, SUBJECT TO CHANGE! Retrieve open tasks for a domain and unit"
        endPointInfo.responses['200'].content['application/json'].schema == [$ref: '#/components/schemas/PageDtoTaskDto']

        and:
        with(endPointInfo.parameters) {
            it*.name ==~ [
                'domainId',
                'unit',
                'size',
                'page',
                'sortBy',
                'sortOrder',
                'assignees',
            ]
            with(it.find{it.name == 'assignees'}) {
                it.description == 'IDs of persons assigned to tasks - pass empty list to fetch unassigned tasks.'
                it.required == false
                it.schema == [type: 'array', items: [type: 'string', format: 'uuid']]
            }
        }
    }

    def "RiskDefinitionChange is well-documented"() {
        expect:
        with(getSchema('RiskDefinitionChange')) {
            it.properties.keySet() ==~ ['changeType']
            it.properties.changeType == [type: 'string', maxLength: 255, minLength: 0]
            it.required ==~ ['changeType']
            it.discriminator == [
                propertyName: 'changeType',
                mapping: [
                    CategoryListAdd: '#/components/schemas/CategoryListAdd',
                    CategoryListRemove: '#/components/schemas/CategoryListRemove',
                    ColorDiff: '#/components/schemas/ColorDiff',
                    ImpactLinks: '#/components/schemas/ImpactLinks',
                    ImpactListResize: '#/components/schemas/ImpactListResize',
                    ImplementationStateListResize: '#/components/schemas/ImplementationStateListResize',
                    NewRiskDefinition: '#/components/schemas/NewRiskDefinition',
                    ProbabilityListResize: '#/components/schemas/ProbabilityListResize',
                    RiskMatrixAdd: '#/components/schemas/RiskMatrixAdd',
                    RiskMatrixDiff: '#/components/schemas/RiskMatrixDiff',
                    RiskMatrixRemove: '#/components/schemas/RiskMatrixRemove',
                    RiskMatrixResize: '#/components/schemas/RiskMatrixResize',
                    RiskValueListResize: '#/components/schemas/RiskValueListResize',
                    TranslationDiff: '#/components/schemas/TranslationDiff'
                ]
            ]
        }
    }

    def "ImpactLinks is well-documented"() {
        expect:
        with(getSchema('ImpactLinks')) {
            it.properties.keySet() ==~ ['changeType']
            it.properties.changeType == [type: 'string', maxLength: 255, minLength: 0]
        }
    }

    def "EqualsExpression is well-documented"() {
        expect:
        with(getSchema('EqualsExpression')) {
            it.keySet() ==~ ['allOf']
            it.allOf == [
                [$ref: '#/components/schemas/VeoExpression'],
                [type: 'object',
                    properties: [
                        left: [$ref: '#/components/schemas/VeoExpression'],
                        right: [$ref: '#/components/schemas/VeoExpression']
                    ]
                ]
            ]
        }
    }

    def "discriminator mapping targets of #entry.key extend it via allOf"() {
        expect:
        def discriminatorMappings = entry.value.discriminator.mapping.values().toUnique()
        !discriminatorMappings.isEmpty()
        verifyEach(discriminatorMappings) { String ref ->
            def subtype = getSchema(ref.substring(schemaPrefix.length()))
            (subtype.allOf ?: [])*.$ref.contains(schemaPrefix + entry.key)
        }

        where:
        entry << parsedApiDocs.components.schemas.entrySet().findAll {
            it.value.containsKey('discriminator') && !it.value.containsKey('oneOf')
        }
    }

    def "#superType and #subType do not form a reference cycle"() {
        given:
        def superTypeSchema = getSchema(superType)
        def subTypeReferences = (superTypeSchema.anyOf ?: [] + superTypeSchema.oneOf ?: [])*.$ref

        expect:
        !subTypeReferences.contains(schemaPrefix + subType)

        where:
        [subType, superType] << parsedApiDocs.components.schemas.collectMany { name, schema ->
            (schema.allOf ?: [])*.$ref.findAll {
                it != null
            } collect {
                [name, it - schemaPrefix]
            }
        }
    }

    def getSchema(String name) {
        def schemas = parsedApiDocs.components.schemas
        schemas[name].tap {
            assert it != null, "Schema $name not found, available schemas: ${schemas.keySet().toSorted()}"
        }
    }

    String getApiDocsString() {
        mvc.perform(get('/v3/api-docs')).andReturn().response.contentAsString
    }

    private static List<String> enumJsonValues(Class enumClass) {
        EnumSet.allOf(enumClass).collect{
            enumClass.getField(it.name()).getAnnotation(JsonProperty).value()
        }
    }
}
