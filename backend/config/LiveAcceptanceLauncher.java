import com.foodai.backend.BackendApplication;
import com.foodai.backend.places.GeoapifyClient;
import java.math.BigDecimal;
import java.net.URI;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import tools.jackson.databind.ObjectMapper;

/** QA only; never registered in production component scanning or packaged as an endpoint. */
public final class LiveAcceptanceLauncher {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String URL = "jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh";
    private static final AtomicInteger ATTEMPTS = new AtomicInteger();
    private static volatile boolean counterInstalled;
    private static Map<String,Object> receipt;
    private static IllegalStateException blocked(String code) { return new IllegalStateException(code); }
    private static void require(boolean value,String code) { if(!value) throw blocked(code); }
    private static String text(Map<String,Object> input,String key) {
        Object value=input.get(key); require(value instanceof String && !((String)value).isBlank(),"PRIVATE_INPUT_REQUIRED"); return (String)value;
    }
    private static int number(Map<String,Object> input,String key) { Object value=input.get(key); require(value instanceof Number,"INTEGER_REQUIRED"); return ((Number)value).intValue(); }
    private static void emit(String type,Object data) {
        // Called only with explicit typed receipts. Never exceptions, request bodies, configuration or logs.
        System.out.println("LIVE_ACCEPT_IPC "+JSON.writeValueAsString(Map.of("type",type,"data",data)));
        System.out.flush();
    }
    private static void url(String actual) {
        require(URL.equals(actual),"EXACT_STAGING_URL_REQUIRED");
        URI uri=URI.create(actual.substring(5));
        require("127.0.0.1".equals(uri.getHost()) && uri.getPort()==3306 && "/foodai_staging".equals(uri.getPath()) && uri.getUserInfo()==null,"INVALID_DATABASE_ENDPOINT");
    }
    private static List<Map<String,Object>> rows(Connection c,String sql,Object... values) throws SQLException {
        List<Map<String,Object>> result=new ArrayList<>();
        try(PreparedStatement query=c.prepareStatement(sql)) {
            query.setQueryTimeout(5); query.setMaxRows(10001);
            for(int i=0;i<values.length;i++) query.setObject(i+1,values[i]);
            try(ResultSet rs=query.executeQuery()) {
                var meta=rs.getMetaData();
                while(rs.next()) {
                    require(result.size()<10000,"SNAPSHOT_ROW_LIMIT");
                    Map<String,Object> row=new LinkedHashMap<>();
                    for(int i=1;i<=meta.getColumnCount();i++) {
                        Object value=rs.getObject(i);
                        if(value instanceof BigDecimal) value=value.toString();
                        else if(value instanceof Timestamp) value=rs.getTimestamp(i,Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant().toString();
                        row.put(meta.getColumnLabel(i),value);
                    }
                    result.add(row);
                }
            }
        }
        return result;
    }
    private static Object scalar(Connection c,String sql) throws SQLException { return rows(c,sql).getFirst().values().iterator().next(); }
    private static boolean partialRevokes(Object value) {
        if(value instanceof Boolean b) return b;
        if(value instanceof Number && ("0".equals(value.toString()) || "1".equals(value.toString()))) return "1".equals(value.toString());
        throw blocked("PARTIAL_REVOKES_UNVERIFIED");
    }
    private static void validatePrivileges(List<?> grants,String roles,String mandatory,Object mode) {
        require(mode instanceof Boolean,"PARTIAL_REVOKES_UNVERIFIED");
        require(grants!=null && !grants.isEmpty() && "NONE".equals(roles) && ("".equals(mandatory) || "NONE".equals(mandatory)),"AMBIGUOUS_DB_ROLES");
        String schema=Boolean.TRUE.equals(mode)?"foodai_staging":"foodai\\_staging";
        var pattern=java.util.regex.Pattern.compile("^(GRANT USAGE ON \\*\\.\\*|GRANT SELECT ON `([^`]+)`\\.\\*) TO `[A-Za-z0-9_.:%-]+`@`[A-Za-z0-9_.:%-]+`$");
        boolean select=false;
        for(Object value:grants) {
            require(value instanceof String,"INVALID_GRANT_EVIDENCE");
            String grant=(String)value;
            var match=pattern.matcher(grant);
            require(!grant.chars().anyMatch(ch->ch<32 || ch==127) && match.matches(),"WRITE_OR_UNRESOLVED_DB_PRIVILEGE");
            if("GRANT USAGE ON *.*".equals(match.group(1))) continue;
            require(schema.equals(match.group(2)),"WRITE_OR_UNRESOLVED_DB_PRIVILEGE");select=true;
        }
        require(select,"STAGING_SELECT_REQUIRED");
    }
    private static Map<String,Object> verify(Connection c,Map<String,Object> input) throws SQLException {
        url(c.getMetaData().getURL()); c.setReadOnly(true);
        require(String.valueOf(scalar(c,"SELECT CURRENT_USER()")).split("@",2)[0].equals(text(input,"dbUsername")),"DATABASE_PRINCIPAL_MISMATCH");
        var identity=rows(c,"SELECT DATABASE() AS db,@@hostname AS host,@@port AS port,@@server_uuid AS uuid").getFirst();
        require("foodai_staging".equals(identity.get("db")) && text(input,"hostname").equals(identity.get("host")) && text(input,"serverUuid").equals(identity.get("uuid")) && ((Number)identity.get("port")).intValue()==3306,"DATABASE_IDENTITY_MISMATCH");
        var owner=rows(c,"SELECT owner FROM _phase1_scope");
        require(owner.size()==1 && text(input,"owner").equals(owner.getFirst().get("owner")),"OWNERSHIP_MISMATCH");
        String roles=String.valueOf(scalar(c,"SELECT CURRENT_ROLE()")), mandatory=String.valueOf(scalar(c,"SELECT @@mandatory_roles"));
        require("NONE".equals(roles) && (mandatory.isEmpty() || "NONE".equals(mandatory)),"AMBIGUOUS_DB_ROLES");
        boolean mode=partialRevokes(scalar(c,"SELECT @@GLOBAL.partial_revokes"));
        List<String> grants=new ArrayList<>();
        for(var row:rows(c,"SHOW GRANTS FOR CURRENT_USER()")) {
            String grant=String.valueOf(row.values().iterator().next()); grants.add(grant);
        }
        validatePrivileges(grants,roles,mandatory,mode);
        require(Boolean.TRUE.equals(input.get("qaOwned")),"QA_OWNERSHIP_REQUIRED");
        var users=rows(c,"SELECT u.id,u.account_status,EXISTS(SELECT 1 FROM user_profiles p WHERE p.user_id=u.id) AS profile_exists,EXISTS(SELECT 1 FROM user_settings s WHERE s.user_id=u.id) AS settings_exist FROM users u WHERE u.email=?",text(input,"qaEmail"));
        require(users.size()==1,"DESIGNATED_QA_MISSING"); var user=users.getFirst();
        require("ACTIVE".equals(user.get("account_status")) && ((Number)user.get("profile_exists")).intValue()==1 && ((Number)user.get("settings_exist")).intValue()==1,"QA_PRECONDITIONS_MISSING");
        // Only scoped presence/digests; never export profile/settings or authentication columns.
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("database","foodai_staging"); result.put("hostname",identity.get("host")); result.put("port",3306); result.put("serverUuid",identity.get("uuid")); result.put("owner",owner.getFirst().get("owner"));
        result.put("grants",grants); result.put("roles",roles); result.put("mandatoryRoles",mandatory); result.put("partialRevokes",mode);
        result.put("qaActive",true); result.put("profileExists",true); result.put("settingsExist",true); result.put("qaOwned",true);
        return result;
    }
    private static String projection(String alias,String prefix) {
        return String.join(",",List.of("source_name","source_record_id","source_url","license_code","permission_verified","source_updated_at","retrieved_at").stream().map(key->alias+"."+key+" AS "+prefix+key).toList());
    }
    private static GeoapifyClient counted(GeoapifyClient delegate,Map<String,Object> input,String nonce,int allowance) {
        return new GeoapifyClient(){
            @Override public byte[] search(String key,byte[] body) {
                require(Instant.parse(text(input,"authorizationExpiresAt")).isAfter(Instant.now()),"LIVE_AUTHORIZATION_EXPIRED");
                int count;
                synchronized(ATTEMPTS) { require(ATTEMPTS.get()<allowance,"REQUEST_BUDGET_EXHAUSTED"); count=ATTEMPTS.incrementAndGet(); }
                emit("PROVIDER_ATTEMPT",Map.of("count",count,"nonce",nonce));
                return delegate.search(key,body);
            }
        };
    }
    @SuppressWarnings("unchecked")
    private static void offlineCheck() {
        require(!partialRevokes(0) && partialRevokes(1) && !partialRevokes(false) && partialRevokes(true),"OFFLINE_MODE_NORMALIZATION_FAILED");
        for(Object value:Arrays.asList(null,"0","OFF",2,-1,0.5,Double.NaN)) {
            boolean rejected=false;
            try {partialRevokes(value);}catch(IllegalStateException expected){rejected="PARTIAL_REVOKES_UNVERIFIED".equals(expected.getMessage());}
            require(rejected,"OFFLINE_UNKNOWN_MODE_ACCEPTED");
        }
        // Optional synthetic corpus from the Node unit suite, never private configuration.
        List<Map<String,Object>> decisions=new ArrayList<>();
        String corpus=System.getenv("FOODAI_OFFLINE_GRANT_CASES");
        if(corpus!=null) {
            List<Map<String,Object>> cases=JSON.readValue(corpus,List.class);
            require(!cases.isEmpty(),"OFFLINE_CORPUS_EMPTY");
            for(var item:cases) {
                boolean accepted=false;String code="ACCEPT";
                try {
                    validatePrivileges((List<?>)item.get("grants"),(String)item.getOrDefault("roles","NONE"),(String)item.getOrDefault("mandatoryRoles",""),item.get("mode"));accepted=true;
                } catch(IllegalStateException expected) {code=expected.getMessage();}
                require(accepted==Boolean.TRUE.equals(item.get("ok")),"OFFLINE_GRANT_EXPECTATION_FAILED");
                decisions.add(Map.of("id",item.get("id"),"accepted",accepted,"code",code));
            }
        }
        url(URL);
        boolean refused=false; try { url(URL.replace("foodai_staging","foodai")); } catch(IllegalStateException expected) { refused=true; }
        require(refused,"OFFLINE_URL_NEGATIVE_FAILED");
        AtomicInteger calls=new AtomicInteger();
        GeoapifyClient fake=new GeoapifyClient(){@Override public byte[] search(String key,byte[] body) {calls.incrementAndGet();return new byte[]{1};}};
        var input=new HashMap<String,Object>(); input.put("authorizationExpiresAt",Instant.now().plusSeconds(60).toString());
        var wrapper=counted(fake,input,"offline-unit-nonce",2); ATTEMPTS.set(0);
        require(wrapper.search("offline-unit-only",new byte[0])[0]==1 && wrapper.search("offline-unit-only",new byte[0])[0]==1,"OFFLINE_DELEGATION_FAILED");
        refused=false;try{wrapper.search("offline-unit-only",new byte[0]);}catch(IllegalStateException expected){refused=true;}
        require(refused && calls.get()==2 && ATTEMPTS.get()==2,"OFFLINE_COUNTER_CAP_FAILED");
        input.put("authorizationExpiresAt",Instant.EPOCH.toString());
        refused=false;try{wrapper.search("offline-unit-only",new byte[0]);}catch(IllegalStateException expected){refused=true;}
        require(refused && calls.get()==2,"OFFLINE_EXPIRED_AUTH_FAILED");
        emit("OFFLINE",Map.of("network",false,"urlNegative",true,"actualCountedDelegateUnit",true,"counterLimit",true,"expiredAuthorization",true,"grantCases",decisions,"modeNormalization",true));
    }
    private static Map<String,Object> snapshot(Connection c,Map<String,Object> input) throws SQLException {
        c.setAutoCommit(false); // JDBC transaction control only; no DDL/DML or fixtures.
        c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        try {
            var recipes=rows(c,"SELECT r.id,r.recipe_key,r.food_id,r.title,r.yield_servings,"+projection("r","")+" FROM recipes r LEFT JOIN foods f ON f.id=r.food_id WHERE r.status='PUBLISHED' AND r.permission_verified=1 AND (r.food_id IS NULL OR f.catalog_status='PUBLISHED') ORDER BY r.id LIMIT 31");
            List<Map<String,Object>> lines=new ArrayList<>(),steps=new ArrayList<>(),nutrition=new ArrayList<>(),prices=new ArrayList<>();
            for(var r:recipes.stream().limit(30).toList()) {
                var selected=rows(c,"SELECT ri.recipe_id,ri.quantity,ri.unit_code,i.id AS ingredient_id,i.ingredient_key,i.name_vi,i.food_state,"+projection("i","i_")+",(SELECT n.id FROM nutrition_references n WHERE n.ingredient_id=i.id AND n.permission_verified=1 AND n.basis_grams=100 AND n.food_state=i.food_state ORDER BY n.retrieved_at DESC,n.id DESC LIMIT 1) AS nutrition_id,(SELECT p.id FROM ingredient_reference_prices p WHERE p.ingredient_id=i.id AND p.permission_verified=1 AND p.reference_only=1 AND p.currency_code='VND' AND p.region_code=? ORDER BY p.observed_at DESC,p.id DESC LIMIT 1) AS price_id FROM recipe_ingredients ri JOIN ingredients i ON i.id=ri.ingredient_id WHERE ri.recipe_id=? ORDER BY ri.id LIMIT 101",input.get("region"),r.get("id"));
                lines.addAll(selected);
                steps.addAll(rows(c,"SELECT recipe_id,step_number,instruction FROM recipe_steps WHERE recipe_id=? ORDER BY step_number LIMIT 101",r.get("id")));
                for(var line:selected) {
                    if(line.get("nutrition_id")!=null) nutrition.addAll(rows(c,"SELECT n.id,n.kcal,n.protein_g,n.fat_g,n.carbs_g,n.food_state,n.basis_grams,n.energy_method,"+projection("n","")+" FROM nutrition_references n WHERE n.id=?",line.get("nutrition_id")));
                    if(line.get("price_id")!=null) prices.addAll(rows(c,"SELECT p.id,p.amount,p.basis_quantity,p.unit_code,p.currency_code,p.region_code,p.observed_at,p.reference_only,"+projection("p","")+" FROM ingredient_reference_prices p WHERE p.id=?",line.get("price_id")));
                }
            }
            Map<String,Object> result=new LinkedHashMap<>(); result.put("now",Instant.now().toString()); result.put("recipes",recipes); result.put("lines",lines); result.put("steps",steps); result.put("nutrition",nutrition); result.put("prices",prices);
            return result;
        } finally { c.rollback(); c.setAutoCommit(true); }
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args) {
        try {
            require(args.length==1 && List.of("verify","snapshot","launch","offline-check").contains(args[0]),"INVALID_OPERATION");
            if("offline-check".equals(args[0])) { offlineCheck(); return; }
            require("LIVE-ACCEPT-01".equals(System.getenv("FOODAI_LIVE_ACCEPT_OPT_IN")),"EXPLICIT_OPT_IN_REQUIRED");
            String inputText=new String(System.in.readNBytes(65537),java.nio.charset.StandardCharsets.UTF_8); require(inputText.length()<=65536,"INPUT_LIMIT");
            Map<String,Object> input=JSON.readValue(inputText,Map.class);
            require(Boolean.TRUE.equals(input.get("authorized")) && "READ_ONLY_STAGING".equals(input.get("authorizationScope")) && Instant.parse(text(input,"authorizationExpiresAt")).isAfter(Instant.now()),"LIVE_AUTHORIZATION_REQUIRED");
            url(text(input,"dbUrl"));
            DriverManager.setLoginTimeout(5);
            if(!"launch".equals(args[0])) {
                try(Connection c=DriverManager.getConnection(URL,text(input,"dbUsername"),text(input,"dbPassword"))) {
                    receipt=verify(c,input); emit("VERIFIED",receipt);
                    if("snapshot".equals(args[0])) emit("SNAPSHOT",snapshot(c,input));
                }
                return;
            }
            launch(input);
        } catch(Exception ignored) {
            // Never include raw driver/Spring/provider/JSON exception or stack trace.
            emit("BLOCKED",Map.of("code","JAVA_GUARD_OR_STARTUP_BLOCKED")); System.exit(2);
        }
    }
    private static void launch(Map<String,Object> input) {
        int allowance=number(input,"placesAllowance"); require(allowance>=0 && allowance<=2,"INVALID_PLACES_ALLOWANCE");
        String nonce=text(input,"nonce"); require(nonce.matches("[a-f0-9]{32,64}"),"RUN_NONCE_REQUIRED");
        // System properties belong solely to this owned child. No files or global environment change.
        Map<String,String> settings=Map.ofEntries(
            Map.entry("spring.datasource.url",URL),Map.entry("spring.datasource.username",text(input,"dbUsername")),Map.entry("spring.datasource.password",text(input,"dbPassword")),
            Map.entry("spring.datasource.hikari.read-only","true"),Map.entry("spring.jpa.hibernate.ddl-auto","validate"),Map.entry("spring.sql.init.mode","never"),
            Map.entry("spring.flyway.enabled","false"),Map.entry("spring.liquibase.enabled","false"),Map.entry("spring.jpa.show-sql","false"),Map.entry("server.address","127.0.0.1"),Map.entry("server.port","0"),
            Map.entry("foodai.data02.enabled","true"),Map.entry("spring.main.banner-mode","off"),Map.entry("logging.level.root","OFF"),Map.entry("debug","false"),Map.entry("trace","false"));
        settings.forEach(System::setProperty);
        SpringApplication app=new SpringApplication(BackendApplication.class); app.setLogStartupInfo(false);
        app.addInitializers(context->{
            var environment=context.getEnvironment();
            require(settings.entrySet().stream().allMatch(e->e.getValue().equals(environment.getProperty(e.getKey()))),"EFFECTIVE_CONFIGURATION_MISMATCH");
            require(environment.getProperty("spring.datasource.jndi-name")==null,"JNDI_FORBIDDEN");
            String hikari=environment.getProperty("spring.datasource.hikari.jdbc-url"); require(hikari==null || URL.equals(hikari),"HIKARI_URL_MISMATCH");
            require(environment.getProperty("spring.datasource.hikari.connection-init-sql")==null && environment.getProperty("spring.datasource.hikari.data-source-class-name")==null,"UNREVIEWED_DATASOURCE_INITIALIZER");
            String hikariUser=environment.getProperty("spring.datasource.hikari.username");
            String hikariPassword=environment.getProperty("spring.datasource.hikari.password");
            require((hikariUser==null || hikariUser.equals(text(input,"dbUsername"))) && (hikariPassword==null || hikariPassword.equals(text(input,"dbPassword"))),"DATASOURCE_CREDENTIAL_OVERRIDE");
            // Check real privileges before a pool can execute its own initialization code.
            try(Connection c=DriverManager.getConnection(URL,text(input,"dbUsername"),text(input,"dbPassword"))) { verify(c,input); }
            catch(SQLException ignored) { throw blocked("PRE_POOL_GUARD_FAILED"); }
            context.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor(){
                @Override public Object postProcessAfterInitialization(Object bean,String name) {
                    if(bean instanceof DataSource source) {
                        try(Connection c=source.getConnection()) { receipt=verify(c,input); receipt.put("actualDataSourceVerified",true); }
                        catch(SQLException ignored) { throw blocked("DATASOURCE_GUARD_FAILED"); }
                    }
                    if(bean instanceof GeoapifyClient delegate) {
                        require(!counterInstalled,"AMBIGUOUS_PROVIDER_CLIENT"); counterInstalled=true;
                        return counted(delegate,input,nonce,allowance);
                    }
                    return bean;
                }
            });
        });
        app.addListeners(event->{
            if(event instanceof ApplicationReadyEvent ready) {
                require(receipt!=null && Boolean.TRUE.equals(receipt.get("actualDataSourceVerified")) && counterInstalled,"BACKEND_BINDING_MISSING");
                var context=(WebServerApplicationContext)ready.getApplicationContext();
                receipt.put("origin","http://127.0.0.1:"+context.getWebServer().getPort()); receipt.put("nonce",nonce); receipt.put("pid",ProcessHandle.current().pid());
                receipt.put("effectiveConfigurationVerified",true); receipt.put("providerCounterVerified",true); emit("READY",receipt);
            }
        });
        app.run();
    }
}
