package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
import com.foodai.backend.datafoundation.DataModel.Provenance;

class AuthoredProvenanceTest {
    @Test void localDraftNeedsExplicitOriginAndPermissionWithoutPretendingExternalLicense() {
        String source="FoodAI AI-assisted draft; not kitchen-tested";
        new Provenance(source,"v1","urn:foodai:authored:data03b:v1","USER_AUTHORIZED_ORIGINAL_DRAFT",true,null,Instant.now()).validate();
        assertThrows(IllegalArgumentException.class,()->new Provenance(source,"v1","urn:foodai:authored:data03b:v1","CC0-1.0",true,null,Instant.now()).validate());
        assertThrows(IllegalArgumentException.class,()->new Provenance("external","v1","urn:foodai:authored:data03b:v1","USER_AUTHORIZED_ORIGINAL_DRAFT",true,null,Instant.now()).validate());
        assertThrows(IllegalArgumentException.class,()->new Provenance(source,"v1","urn:foodai:authored:data03b:v1?key=secret","USER_AUTHORIZED_ORIGINAL_DRAFT",true,null,Instant.now()).validate());
        assertThrows(IllegalArgumentException.class,()->new Provenance(source,"v1","urn:foodai:authored:data03b:v1","USER_AUTHORIZED_ORIGINAL_DRAFT",false,null,Instant.now()).validate());
    }
}
