package com.foodai.backend.datafoundation;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import tools.jackson.databind.*;

/** FC01 immutable, bounded registry and scope. Structural checks do not grant source rights. */
public final class ChainPriceCatalog {
    private ChainPriceCatalog() {}
    public static final String CHECK="(chain_id IS NULL AND chain_registry_sha256 IS NULL AND price_channel IS NULL AND price_scope IS NULL AND source_policy_sha256 IS NULL) OR (chain_id IS NOT NULL AND chain_registry_sha256 IS NOT NULL AND price_channel IS NOT NULL AND price_scope IS NOT NULL AND source_policy_sha256 IS NOT NULL AND chain_id REGEXP '^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$' AND chain_registry_sha256 REGEXP '^[0-9a-f]{64}$' AND source_policy_sha256 REGEXP '^[0-9a-f]{64}$' AND price_channel IN ('RETAIL','ONLINE') AND cost_basis IS NOT NULL AND cost_basis IN ('PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE') AND amount_upper IS NOT NULL AND amount_upper>=amount AND price_conditions IS NOT NULL AND price_conditions IN ('REGULAR_RETAIL','UNCONDITIONAL_PROMOTION') AND (price_conditions<>'UNCONDITIONAL_PROMOTION' OR valid_until IS NOT NULL) AND JSON_TYPE(price_scope)='OBJECT' AND JSON_CONTAINS_PATH(price_scope,'all','$.type','$.region','$.channel','$.observationScope','$.originBranchRef','$.evidenceUrl','$.evidenceSha256','$.basisOfUse','$.branchApplicability','$.priceUniformity')=1 AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.type'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.region'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.channel'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.observationScope'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.evidenceUrl'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.evidenceSha256'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.basisOfUse'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.branchApplicability'))='STRING' AND JSON_TYPE(JSON_EXTRACT(price_scope,'$.priceUniformity'))='STRING' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.type'))='CHAIN_REFERENCE' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.region'))=region_code AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.region'))='DN_PILOT' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.channel'))=price_channel AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.observationScope')) IN ('CHAIN_PUBLICATION','REGIONAL_PUBLICATION','BRANCH_PUBLICATION','ONLINE_STOREFRONT') AND (JSON_TYPE(JSON_EXTRACT(price_scope,'$.originBranchRef'))='NULL' OR (JSON_TYPE(JSON_EXTRACT(price_scope,'$.originBranchRef'))='STRING' AND CHAR_LENGTH(JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.originBranchRef'))) BETWEEN 1 AND 200)) AND (JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.observationScope'))<>'BRANCH_PUBLICATION' OR JSON_TYPE(JSON_EXTRACT(price_scope,'$.originBranchRef'))='STRING') AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.evidenceUrl')) REGEXP '^https://' AND CHAR_LENGTH(JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.evidenceUrl'))) BETWEEN 9 AND 2048 AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.evidenceSha256')) REGEXP '^[0-9a-f]{64}$' AND CHAR_LENGTH(TRIM(JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.basisOfUse')))) BETWEEN 1 AND 2000 AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.branchApplicability'))='UNVERIFIED' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,'$.priceUniformity'))='NOT_ASSERTED')";
    public static final String VERSION="FC01_CHAIN_V1", REGION="DN_PILOT";
    public record Chain(String id,String name) {}
    public record Registry(String hash,String version,Instant checkedAt,Map<String,Chain> chains) {
        public Registry { chains=Collections.unmodifiableMap(new TreeMap<>(chains)); }
        public Chain required(String id) { validId(id);var chain=chains.get(id);require(chain!=null);return chain; }
    }
    public record Scope(String type,String region,String channel,String observationScope,String originBranchRef,
                        String evidenceUrl,String evidenceSha256,String basisOfUse,String branchApplicability,String priceUniformity) {}
    public record Metadata(Chain chain,String registryHash,String sourcePolicyHash,Scope scope) {
        public Metadata {
            require(chain!=null&&scope!=null);validId(chain.id());text(chain.name(),200);
            hash(registryHash);hash(sourcePolicyHash);validateScope(scope);
        }
    }
    public static void require(boolean ok) { if(!ok)throw new IllegalArgumentException("FC01 registry/scope rejected"); }
    public static String text(String value,int max) {
        require(value!=null&&!value.isBlank()&&value.length()<=max&&!value.chars().anyMatch(c->c<32||c==127));return value;
    }
    public static String validId(String value) { require(value!=null&&value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}"));return value; }
    public static String hash(String value) { require(value!=null&&value.matches("[0-9a-f]{64}"));return value; }
    public static String channel(String value) { require(Set.of("RETAIL","ONLINE").contains(value));return value; }
    public static String https(String value) {
        text(value,2048);URI uri;try{uri=URI.create(value);}catch(RuntimeException e){throw new IllegalArgumentException("FC01 URL rejected");}
        require("https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getRawUserInfo()==null);return value;
    }
    public static Instant instant(String value) {
        require(value!=null&&value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,3})?Z"));
        return Instant.parse(value);
    }
    private static String string(JsonNode node,String field) { require(node!=null&&node.path(field).isString());return node.path(field).asString(); }
    public static Registry registry(byte[] bytes,Clock clock) {
        require(bytes!=null&&bytes.length>0&&bytes.length<=1048576);
        var root=new ObjectMapper().readTree(bytes);
        require(root.path("schemaVersion").isInt()&&root.path("schemaVersion").asInt()==1);
        String version=text(string(root,"registryVersion"),200);Instant checked=instant(string(root,"checkedAt"));
        require(!checked.isAfter(clock.instant())&&root.path("chains").isArray()&&root.path("chains").size()<=100);
        var chains=new TreeMap<String,Chain>();
        for(var node:root.path("chains")) {
            var chain=new Chain(validId(string(node,"id")),text(string(node,"name"),200));
            require(REGION.equals(string(node,"region"))&&node.path("permissionVerified").isBoolean()&&node.path("permissionVerified").asBoolean());
            text(string(node,"permissionBasis"),2000);https(string(node,"evidenceUrl"));hash(string(node,"evidenceSha256"));
            require(!instant(string(node,"checkedAt")).isAfter(checked)&&chains.put(chain.id(),chain)==null);
        }
        return new Registry(ReferenceRecipePreparation.bytesHash(bytes),version,checked,chains);
    }
    public static Scope scope(JsonNode value) {
        require(value!=null&&value.isObject()&&value.has("originBranchRef"));
        String branch=value.path("originBranchRef").isNull()?null:string(value,"originBranchRef");
        var scope=new Scope(string(value,"type"),string(value,"region"),string(value,"channel"),string(value,"observationScope"),branch,
                string(value,"evidenceUrl"),string(value,"evidenceSha256"),string(value,"basisOfUse"),string(value,"branchApplicability"),string(value,"priceUniformity"));
        validateScope(scope);return scope;
    }
    public static void validateScope(Scope scope) {
        require(scope!=null&&"CHAIN_REFERENCE".equals(scope.type())&&REGION.equals(scope.region()));channel(scope.channel());
        require(Set.of("CHAIN_PUBLICATION","REGIONAL_PUBLICATION","BRANCH_PUBLICATION","ONLINE_STOREFRONT").contains(scope.observationScope()));
        if(scope.originBranchRef()!=null)text(scope.originBranchRef(),200);
        require(!"BRANCH_PUBLICATION".equals(scope.observationScope())||scope.originBranchRef()!=null);
        https(scope.evidenceUrl());hash(scope.evidenceSha256());text(scope.basisOfUse(),2000);
        require("UNVERIFIED".equals(scope.branchApplicability())&&"NOT_ASSERTED".equals(scope.priceUniformity()));
    }
    public static String json(Scope scope) { validateScope(scope);return new ObjectMapper().writeValueAsString(scope); }
}
