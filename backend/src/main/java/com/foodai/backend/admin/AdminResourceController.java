package com.foodai.backend.admin;

import com.foodai.backend.auth.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminResourceController {
    private final AdminReadService reads;
    private final AdminMutationService mutations;
    public AdminResourceController(AdminReadService reads,AdminMutationService mutations){this.reads=reads;this.mutations=mutations;}
    @GetMapping("/{resource}")
    public ResponseEntity<?> list(@AuthenticationPrincipal CurrentUser user,@PathVariable String resource,HttpServletRequest request){
        AdminAuthorization.require(user);
        var data=reads.list(AdminResourcePolicy.resource(resource),request.getParameterMap());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(AdminResponse.success("Admin resources loaded.",data));
    }
    @GetMapping("/{resource}/{id}")
    public ResponseEntity<?> detail(@AuthenticationPrincipal CurrentUser user,@PathVariable String resource,@PathVariable String id,HttpServletRequest request){
        AdminAuthorization.require(user);if(!request.getParameterMap().isEmpty())throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        var data=reads.detail(AdminResourcePolicy.resource(resource),AdminReadService.positive(id));
        var response=ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if(data.containsKey("version"))response.eTag('"'+data.get("version").toString()+'"');
        return response.body(AdminResponse.success("Admin resource loaded.",data));
    }
    @PatchMapping("/{resource}/{id}")
    public ResponseEntity<?> patch(@AuthenticationPrincipal CurrentUser user,@PathVariable String resource,@PathVariable String id,
            @RequestBody tools.jackson.databind.JsonNode body,HttpServletRequest request){
        AdminAuthorization.require(user);if(!request.getParameterMap().isEmpty())throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        var result=mutations.patch(user,AdminResourcePolicy.resource(resource),AdminReadService.positive(id),body,
                request.getHeader("Idempotency-Key"),request.getHeader("If-Match"));
        return ResponseEntity.status(result.status()).cacheControl(CacheControl.noStore()).eTag('"'+result.data().get("version").toString()+'"')
                .body(AdminResponse.success("Admin resource updated.",result.data()));
    }
    @PostMapping("/{resource}")
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser user,@PathVariable String resource,@RequestBody tools.jackson.databind.JsonNode body,HttpServletRequest request){
        AdminAuthorization.require(user);if(!request.getParameterMap().isEmpty())throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        var result=mutations.create(user,AdminResourcePolicy.resource(resource),body,request.getHeader("Idempotency-Key"));
        return ResponseEntity.status(result.status()).cacheControl(CacheControl.noStore()).location(java.net.URI.create("/api/v1/admin/"+resource+"/"+result.data().get("id")))
                .eTag('"'+result.data().get("version").toString()+'"').body(AdminResponse.success("Admin resource created.",result.data()));
    }
    @DeleteMapping("/{resource}/{id}")
    public ResponseEntity<?> delete(@AuthenticationPrincipal CurrentUser user,@PathVariable String resource,@PathVariable String id,
            @RequestBody(required=false) tools.jackson.databind.JsonNode body,HttpServletRequest request){
        AdminAuthorization.require(user);if(!request.getParameterMap().isEmpty()||body!=null&&!body.isNull())throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
        var result=mutations.delete(user,AdminResourcePolicy.resource(resource),AdminReadService.positive(id),request.getHeader("Idempotency-Key"),request.getHeader("If-Match"));
        return ResponseEntity.status(result.status()).cacheControl(CacheControl.noStore()).body(AdminResponse.success("Admin resource deleted.",result.data()));
    }
}
