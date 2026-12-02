package com.foodai.backend.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.auth.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;

class AdminDashboardTest {
    static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-01T00:15:00Z"),ZoneOffset.UTC);
    @Test void daysBoundariesAndZeroActivityAreBasedOnSuccessfulQueries(){
        var jdbc=mock(JdbcTemplate.class);var service=new AdminDashboardService(jdbc,CLOCK);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
        for(int days:new int[]{1,30,90}){
            var result=service.trends(days);assertEquals(days,result.points().size());assertEquals("UTC",result.timezone());
            assertEquals(LocalDate.parse("2026-12-01"),result.to());assertEquals(0,result.points().getFirst().recognitions());
        }
        assertThrows(AdminFailure.class,()->service.trends(0));assertThrows(AdminFailure.class,()->service.trends(91));
    }
    @Test void pendingAndFailureMappingNeverPretendRecognitionAccuracy(){
        var jdbc=mock(JdbcTemplate.class, invocation->{
            if(invocation.getMethod().getName().equals("queryForList")){
                String sql=invocation.getArgument(0);
                return sql.contains("FROM users")?List.of(Map.of("day",LocalDate.parse("2026-12-01"),"users_created",2L)):
                        List.of(Map.of("day",LocalDate.parse("2026-12-01"),"recognitions",5L,"success",1L,"failure",2L,"pending",2L));
            }
            return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
        });
        var point=new AdminDashboardService(jdbc,CLOCK).trends(1).points().getFirst();
        assertEquals(2,point.usersCreated());assertEquals(5,point.recognitions());assertEquals(2,point.pending());
    }
    @Test void unknownSourceTimezoneAndDbOutageDoNotReturnFakeZeroKpis(){
        var jdbc=mock(JdbcTemplate.class);
        assertEquals(503,assertThrows(AdminFailure.class,()->new AdminDashboardService(jdbc,CLOCK,"",null,null,"").trends(1)).status());
        verifyNoInteractions(jdbc);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("TEST_ONLY"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->new AdminDashboardService(jdbc,CLOCK).trends(1));
    }
    @Test void sourceOffsetIsExplicitAndGroupDayRemainsUtc(){
        var jdbc=mock(JdbcTemplate.class);var service=new AdminDashboardService(jdbc,CLOCK,"+07:00",null,null,"");
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());service.trends(1);
        verify(jdbc).queryForList(contains("FROM users"),eq("+07:00"),eq("2026-12-01 07:00:00.000"),eq("2026-12-01 07:15:00.000"));
    }
    @Test void ordinaryUserCannotReachServiceAndBadQueriesAreRejected(){
        var service=mock(AdminDashboardService.class);var controller=new AdminDashboardController(service);
        var request=new MockHttpServletRequest();var user=new CurrentUser(7L,"test@example.invalid","Synthetic","USER",0);
        assertEquals(403,assertThrows(AdminFailure.class,()->controller.trends(user,request)).status());verifyNoInteractions(service);
        var admin=new CurrentUser(7L,"test@example.invalid","Synthetic","ADMIN",0);request.addParameter("days","91");
        // Service owns the range check; use a valid service for the HTTP boundary below.
        var actual=new AdminDashboardController(new AdminDashboardService(mock(JdbcTemplate.class),CLOCK));
        assertEquals(400,assertThrows(AdminFailure.class,()->actual.trends(admin,request)).status());
        request.addParameter("days","30");assertEquals(400,assertThrows(AdminFailure.class,()->controller.trends(admin,request)).status());
    }
}
