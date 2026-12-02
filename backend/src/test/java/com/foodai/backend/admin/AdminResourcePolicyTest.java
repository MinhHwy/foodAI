package com.foodai.backend.admin;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AdminResourcePolicyTest {
    @Test void auditIsReadOnlyAndUsersCannotBeCreatedOrDeleted(){
        for(String method:new String[]{"POST","PATCH","DELETE"})assertEquals(405,
                assertThrows(AdminFailure.class,()->AdminResourcePolicy.method(AdminResourcePolicy.Resource.audit_logs,method)).status());
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.method(AdminResourcePolicy.Resource.users,"POST"));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.method(AdminResourcePolicy.Resource.prices,"DELETE"));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.resource("stores"));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.resource("images"));
    }
    @Test void filtersAreResourceSpecificAndRejectDuplicates(){
        AdminResourcePolicy.query(AdminResourcePolicy.Resource.prices,Map.of("region",new String[]{"TEST_REGION"}));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.query(AdminResourcePolicy.Resource.users,Map.of("region",new String[]{"TEST_REGION"})));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.query(AdminResourcePolicy.Resource.prices,Map.of("q",new String[]{"one","two"})));
    }
    @Test void noMassAssignmentOrObservationOverwrite(){
        var mapper=new ObjectMapper();
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.patch(AdminResourcePolicy.Resource.users,mapper.readTree("{\"passwordHash\":\"TEST_ONLY\"}")));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.patch(AdminResourcePolicy.Resource.users,mapper.readTree("{\"email\":\"test@example.invalid\"}")));
        assertThrows(AdminFailure.class,()->AdminResourcePolicy.patch(AdminResourcePolicy.Resource.prices,mapper.readTree("{\"lower\":1}")));
        AdminResourcePolicy.patch(AdminResourcePolicy.Resource.users,mapper.readTree("{\"status\":\"SUSPENDED\"}"));
    }
}
