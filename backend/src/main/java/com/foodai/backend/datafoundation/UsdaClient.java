package com.foodai.backend.datafoundation;

import java.net.*;
import java.net.http.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import tools.jackson.databind.*;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Bounded ID-based, in-memory cache only. Never invoked by menu page rendering. */
public final class UsdaClient {
    public enum EnergyMethod { LEGACY(1008), ATWATER_GENERAL(2047), ATWATER_SPECIFIC(2048);
        final int id; EnergyMethod(int id) { this.id=id; } }
    public static final class Failure extends RuntimeException {
        public Failure(String code) { super(code); }
    }
    public record Reference(long fdcId, String description, Nutrition nutrition) {}
    private record Cached(Reference reference, Instant expires) {}
    private final HttpClient transport; private final ObjectMapper json; private final String key;
    private final Clock clock; private final EnergyMethod energy; private final Duration ttl;
    private final Map<String,Cached> cache = new LinkedHashMap<>();
    public UsdaClient(HttpClient transport,ObjectMapper json,String key,Clock clock,EnergyMethod energy,Duration ttl) {
        if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofDays(7))>0) throw invalid();
        this.transport=transport; this.json=json; this.key=key; this.clock=clock; this.energy=energy; this.ttl=ttl;
    }
    public synchronized Reference fetch(long id, FoodState reviewedState) {
        if (id<=0 || reviewedState==null) throw invalid();
        String cacheKey=id+":"+reviewedState; Cached old=cache.get(cacheKey);
        if (old!=null && clock.instant().isBefore(old.expires())) return old.reference();
        if (key==null || key.isBlank()) throw new Failure("USDA_NOT_CONFIGURED");
        CompletableFuture<HttpResponse<byte[]>> pending=null;
        try {
            HttpRequest request=HttpRequest.newBuilder(URI.create("https://api.nal.usda.gov/fdc/v1/food/"+id))
                    .timeout(Duration.ofSeconds(6)).header("X-Api-Key",key).header("Accept","application/json").GET().build();
            // Streaming body is capped before accumulation; deadline covers consumption too.
            pending=transport.sendAsync(request, info -> new BoundedBody());
            HttpResponse<byte[]> response=pending.get(6,TimeUnit.SECONDS);
            if (response.statusCode()==429) throw new Failure("USDA_QUOTA");
            if (response.statusCode()==401 || response.statusCode()==403) throw new Failure("USDA_CONFIGURATION");
            if (response.statusCode()==404) throw new Failure("USDA_NOT_FOUND");
            if (response.statusCode()!=200) throw new Failure("USDA_UPSTREAM");
            Reference result=map(response.body(),id,reviewedState);
            cache.entrySet().removeIf(e -> !clock.instant().isBefore(e.getValue().expires()));
            if (cache.size()>=200) cache.remove(cache.keySet().iterator().next());
            cache.put(cacheKey,new Cached(result,clock.instant().plus(ttl))); return result;
        } catch (Failure safe) { throw safe;
        } catch (TimeoutException ignored) { if (pending!=null) pending.cancel(true); throw new Failure("USDA_TIMEOUT");
        } catch (InterruptedException ignored) { if (pending!=null) pending.cancel(true); Thread.currentThread().interrupt(); throw new Failure("USDA_INTERRUPTED");
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof HttpTimeoutException) throw new Failure("USDA_TIMEOUT");
            throw new Failure("USDA_UNAVAILABLE_OR_INVALID_RESPONSE");
        } catch (Exception ignored) { throw new Failure("USDA_UNAVAILABLE_OR_INVALID_RESPONSE"); }
    }
    Reference map(byte[] body,long expected,FoodState reviewedState) {
        if (body.length>512*1024) throw new Failure("USDA_INVALID_RESPONSE");
        JsonNode root=json.readTree(body);
        String type=root.path("dataType").asString();
        if (root.path("fdcId").asLong()!=expected || !Set.of("Foundation","SR Legacy").contains(type)
                || !root.path("foodNutrients").isArray()) throw new Failure("USDA_UNSUPPORTED_BASIS_OR_RESPONSE");
        Map<Integer,BigDecimal> nutrients=new HashMap<>();
        for (JsonNode entry:root.path("foodNutrients")) {
            JsonNode nutrient=entry.path("nutrient"); int id=nutrient.path("id").asInt();
            if (!Set.of(1003,1004,1005,energy.id).contains(id)) continue;
            String unit=nutrient.path("unitName").asString().toUpperCase(Locale.ROOT);
            if (!(id==energy.id ? "KCAL" : "G").equals(unit) || !entry.path("amount").isNumber()) continue;
            BigDecimal amount=new BigDecimal(entry.path("amount").toString());
            if (amount.signum()<0 || nutrients.putIfAbsent(id,amount)!=null) throw new Failure("USDA_AMBIGUOUS_NUTRIENT");
        }
        Instant updated=null;
        String date=root.path("publicationDate").asString("");
        if (!date.isBlank()) {
            try { updated=LocalDate.parse(date,java.time.format.DateTimeFormatter.ofPattern("M/d/yyyy")).atStartOfDay(ZoneOffset.UTC).toInstant(); }
            catch (Exception ignored) { /* Unknown date stays null; retrieval is recorded separately. */ }
        }
        Provenance source=new Provenance("USDA_FDC",Long.toString(expected),"https://fdc.nal.usda.gov/food-details/"+expected,
                "CC0-1.0",true,updated,clock.instant());
        Nutrition nutrition=new Nutrition(nutrients.get(energy.id),nutrients.get(1003),nutrients.get(1004),nutrients.get(1005),reviewedState,energy.name(),source);
        nutrition.validate(); return new Reference(expected,root.path("description").asString(),nutrition);
    }
    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> future=new CompletableFuture<>();
        private final java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream(); private Flow.Subscription subscription;
        public CompletionStage<byte[]> getBody() { return future; }
        public void onSubscribe(Flow.Subscription value) { subscription=value; value.request(1); }
        public void onNext(List<java.nio.ByteBuffer> buffers) {
            for (var buffer:buffers) {
                if ((long)bytes.size()+buffer.remaining()>512*1024) { subscription.cancel(); future.completeExceptionally(new Failure("USDA_BODY_LIMIT")); return; }
                byte[] chunk=new byte[buffer.remaining()]; buffer.get(chunk); bytes.writeBytes(chunk);
            } subscription.request(1);
        }
        public void onError(Throwable ignored) { future.completeExceptionally(new Failure("USDA_BODY_ERROR")); }
        public void onComplete() { future.complete(bytes.toByteArray()); }
    }
}
