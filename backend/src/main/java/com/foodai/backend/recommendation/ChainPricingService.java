package com.foodai.backend.recommendation;

import java.time.*;
import java.util.*;
import com.foodai.backend.datafoundation.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static com.foodai.backend.recommendation.RecommendationPricing.*;
import static com.foodai.backend.recommendation.ChainPricingContract.*;

/** Reprices immutable recipe snapshots. No price collection, writes or provider access. */
public final class ChainPricingService {
    private final RecommendationCatalog catalog;
    private final ChainPriceCatalog.Registry registry;
    private final Clock clock;
    private final boolean enabled;
    public ChainPricingService(RecommendationCatalog catalog,ChainPriceCatalog.Registry registry,Clock clock,boolean enabled){this.catalog=catalog;this.registry=registry;this.clock=clock;this.enabled=enabled;}
    private void ready(){if(!enabled)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");}
    public ChainsResponse chains(String region,String channel){
        ChainPriceCatalog.require(ChainPriceCatalog.REGION.equals(region));ChainPriceCatalog.channel(channel);ready();Instant now=clock.instant();
        var counts=catalog.chainCounts(region,channel,registry,now);var chains=new ArrayList<ChainInfo>();
        for(var c:registry.chains().values()){Long count=counts.get(c.id());if(count==null||count<0)throw new IllegalStateException("Chain count unavailable");chains.add(new ChainInfo(c.id(),c.name(),count,count>0));}
        return new ChainsResponse(ChainPriceCatalog.VERSION,region,channel,now,List.copyOf(chains),NOTICES);
    }
    public Response recommend(Request request,RecommendationEngine engine){
        ready();var chain=registry.required(request.chainId());Instant now=engine.evaluationTime();
        var snapshot=catalog.loadChain(request.region(),request.priceChannel(),chain.id(),registry,now,List.of());
        var response=engine.recommend(request,snapshot,now);
        String hash=response.meals().isEmpty()?null:MenuContext.capture(request.people(),request.region(),MenuContext.selections(response.meals()),snapshot).hash();
        var original=Objects.requireNonNull(response.pricing());
        var pricing=new Summary(original.currency(),original.quality(),original.evaluatedAt(),original.menuCost(),original.budgetAssessment(),original.shoppingScopes(),
                new ChainSummary(chain,request.priceChannel(),"CHAIN_REFERENCE",true,hash,true,"UNVERIFIED"));
        var notices=new LinkedHashSet<>(response.notices());notices.addAll(NOTICES);
        return new Response(response.status(),response.budgetStatus(),response.dataStatus(),response.budgetVnd(),response.people(),response.mealCount(),response.region(),response.meals(),response.estimates(),true,response.costBasis(),response.algorithmVersion(),response.evaluatedRecipes(),response.searchExpansions(),response.searchTruncated(),List.copyOf(notices),ChainPriceCatalog.VERSION,pricing);
    }
    public CompareResponse compare(CompareRequest request){
        ready();request.chainIds().forEach(registry::required);Instant now=clock.instant();
        var loaded=catalog.loadChains(request.region(),request.priceChannel(),request.chainIds(),registry,now,request.recipeIds());
        MenuContext.Snapshot context;
        try{context=MenuContext.capture(request.people(),request.region(),request.meals(),loaded.context());}
        catch(IllegalArgumentException e){throw new RecommendationController.Failure(409,"MENU_CONTEXT_CHANGED");}
        if(!context.hash().equals(request.menuContextHash()))throw new RecommendationController.Failure(409,"MENU_CONTEXT_CHANGED");
        var results=new ArrayList<ChainResult>();
        for(String id:request.chainIds().stream().sorted().toList()){
            var chainCatalog=loaded.chains().get(id);if(chainCatalog==null)throw new IllegalStateException("Missing chain snapshot");
            if(!MenuContext.capture(request.people(),request.region(),request.meals(),chainCatalog).hash().equals(context.hash()))throw new RecommendationController.Failure(409,"MENU_CONTEXT_CHANGED");
            results.add(priceChain(request,id,chainCatalog,context,now));
        }
        return new CompareResponse(ChainPriceCatalog.VERSION,now,context.hash(),request.people(),request.region(),request.priceChannel(),request.budgetVnd(),"VND","ESTIMATED",true,"UNVERIFIED",NOTICES,context.menu(),List.copyOf(results),comparison(results));
    }
    private ChainResult priceChain(CompareRequest request,String chainId,Catalog catalog,MenuContext.Snapshot context,Instant now){
        var candidates=new HashMap<Long,Candidate>();catalog.candidates().forEach(c->candidates.put(c.id(),c));
        var lines=new ArrayList<ChainLine>();var meals=new ArrayList<Meal>();
        for(var meal:context.menu()){
            var dishes=new ArrayList<Dish>();
            for(var dish:meal.dishes()){
                var candidate=candidates.get(dish.recipeId());var ingredients=new ArrayList<IngredientAmount>();int index=0;
                for(var ingredient:dish.ingredients()){
                    var data=candidate.ingredients().get(ingredient.key());var quote=data==null?null:data.quote();
                    String missing=quote==null?"MISSING":quote.chain()==null?"UNSCOPED_LEGACY":!quote.chain().chain().id().equals(chainId)?"CHAIN_MISMATCH":!quote.chain().scope().channel().equals(request.priceChannel())?"CHANNEL_MISMATCH":!quote.chain().registryHash().equals(registry.hash())?"SCOPE_UNAPPROVED":null;
                    LinePricing line=missing==null?RecommendationPricing.line(quote,ingredient.quantity(),ingredient.unit(),request.region(),now,request.people()):
                        new LinePricing(Basis.UNKNOWN,"ESTIMATED","MISSING",List.of(missing),null,RecommendationPricing.unknown(1,request.people()));
                    lines.add(new ChainLine(meal.mealNumber(),dish.recipeId(),index++,ingredient.key(),ingredient.state(),ingredient.quantity(),ingredient.unit(),line));
                    ingredients.add(new IngredientAmount(ingredient.key(),ingredient.name(),ingredient.state(),ingredient.quantity(),ingredient.unit(),ingredient.ingredientSource(),ingredient.nutritionSource(),line.unitPrice()==null?null:quote.source(),line));
                }
                var cost=RecommendationPricing.sum(ingredients.stream().map(i->i.pricing().cost()).toList(),request.people());
                dishes.add(new Dish(dish.recipeId(),dish.recipeKey(),candidate.recipe().foodId(),dish.title(),dish.servings(),List.copyOf(ingredients),dish.steps(),dish.recipeSource(),new RecipeCalculator.Result(Map.of(),"INGREDIENT_REFERENCE",true),cost));
            }
            meals.add(new Meal(meal.mealNumber(),List.copyOf(dishes),RecommendationPricing.sum(dishes.stream().map(Dish::pricing).toList(),request.people())));
        }
        var summary=RecommendationPricing.summary(List.copyOf(meals),request.people(),request.budgetVnd(),now);
        int eligible=(int)lines.stream().filter(l->l.pricing().eligibility().equals("ELIGIBLE")).count();
        return new ChainResult(registry.required(chainId),"CHAIN_REFERENCE",summary.menuCost(),summary.budgetAssessment(),summary.shoppingScopes(),List.copyOf(lines),new Coverage(lines.size(),eligible,lines.size()-eligible));
    }
    public static Comparison comparison(List<ChainResult> results){
        var complete=results.stream().filter(r->r.menuCost().status().equals("COMPLETE")).map(r->r.chain().id()).sorted().toList();
        if(results.size()==1)return new Comparison("SINGLE_CHAIN",null,complete,List.of());
        if(complete.size()!=results.size())return new Comparison("INSUFFICIENT_DATA",null,complete,List.of());
        var basis=results.getFirst().lines().stream().map(l->l.pricing().basis()).toList();
        if(results.stream().anyMatch(r->!r.lines().stream().map(l->l.pricing().basis()).toList().equals(basis)))return new Comparison("BASIS_MISMATCH",null,complete,List.of());
        var dominance=new ArrayList<Dominance>();String winner=null;
        for(var a:results){int wins=0;for(var b:results)if(a!=b&&a.menuCost().upper().compareTo(b.menuCost().lower())<0){dominance.add(new Dominance(a.chain().id(),b.chain().id()));wins++;}
            if(wins==results.size()-1)winner=a.chain().id();}
        dominance.sort(Comparator.comparing(Dominance::cheaperChainId).thenComparing(Dominance::otherChainId));
        return new Comparison(winner==null?"OVERLAPPING_RANGES":"DETERMINATE",winner,complete,List.copyOf(dominance));
    }
}
