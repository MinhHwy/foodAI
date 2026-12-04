package com.foodai.backend.recommendation;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import static com.foodai.backend.recommendation.RecommendationContract.*;

/** Identity enrichment only; recipe publication/provenance remains the existing catalog's responsibility. */
public class CookHomeCatalogAdapter {
    public record Identity(long id,String key,String state) {}
    public record Snapshot(Catalog recipes,Map<String,Identity> byKey,Map<Long,Identity> byId) {}
    private final RecommendationCatalog catalog;private final JdbcTemplate jdbc;
    public CookHomeCatalogAdapter(RecommendationCatalog catalog,JdbcTemplate jdbc){this.catalog=catalog;this.jdbc=jdbc;}
    public Snapshot load(CookHomeContract.Request request,Instant now){
        Catalog recipes=request.recalculation()?catalog.loadSelectedRecipes(request.region(),now,
                request.selection().stream().flatMap(s->s.recipeIds().stream()).toList()):catalog.load(request.region(),PricingMode.LEGACY_SCALAR,now);
        return enrich(recipes,request);
    }
    public Snapshot loadDish(CookHomeContract.Request request,Instant now,Long foodId,Long recipeId){
        return enrich(catalog.loadDish(request.region(),now,foodId,recipeId),request);
    }
    private Snapshot enrich(Catalog recipes,CookHomeContract.Request request){
        Set<String> keys=new LinkedHashSet<>();recipes.candidates().forEach(c->keys.addAll(c.ingredients().keySet()));
        if(keys.size()>3000)throw new IllegalStateException("Catalog identity limit");
        var args=new ArrayList<Object>(keys);request.pantry().forEach(p->args.add(p.ingredientId()));
        var byKey=new HashMap<String,Identity>();var byId=new HashMap<Long,Identity>();
        if(!args.isEmpty()){
            String keyPredicate=keys.isEmpty()?"1=0":"ingredient_key IN ("+String.join(",",Collections.nCopies(keys.size(),"?"))+")";
            String pantryPredicate=request.pantry().isEmpty()?"1=0":"id IN ("+String.join(",",Collections.nCopies(request.pantry().size(),"?"))+")";
            jdbc.query("SELECT id,ingredient_key,food_state FROM ingredients WHERE "+keyPredicate+" OR "+pantryPredicate,
                    rs->{var i=new Identity(rs.getLong("id"),rs.getString("ingredient_key"),rs.getString("food_state"));byKey.put(i.key,i);byId.put(i.id,i);},args.toArray());
        }
        if(!byKey.keySet().containsAll(keys))throw new IllegalStateException("Catalog identity mismatch");
        return new Snapshot(recipes,Map.copyOf(byKey),Map.copyOf(byId));
    }
}
