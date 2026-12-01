package com.foodai.backend.places;

import java.time.Clock;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.*;

@Service
public class PlacesService {
    private final GeoapifyClient client;
    private final ObjectMapper json;
    private final String key;
    private final PlacesBudget budget;
    public PlacesService(GeoapifyClient client, ObjectMapper json,
            @Value("${GEOAPIFY_API_KEY:}") String key,
            @Value("${FOODAI_PLACES_DAILY_LIMIT:1000}") int dailyLimit) {
        this.client=client; this.json=json; this.key=key; this.budget=new PlacesBudget(Clock.systemUTC(),dailyLimit);
    }
    static List<String> categories(String mode, String category) {
        Map<String,List<String>> filters="grocery".equals(mode) ? Map.of(
            "all",List.of("commercial.marketplace","commercial.supermarket","commercial.convenience","commercial.food_and_drink"),
            "market",List.of("commercial.marketplace"), "supermarket",List.of("commercial.supermarket"),
            "convenience",List.of("commercial.convenience"), "food",List.of("commercial.food_and_drink")) :
            "restaurant".equals(mode) ? Map.of("all",List.of("catering.restaurant","catering.fast_food","catering.cafe"),
            "restaurant",List.of("catering.restaurant"),"cafe",List.of("catering.cafe"),"fast_food",List.of("catering.fast_food")) : Map.of();
        List<String> selected=filters.get(category);
        if (selected==null) throw new PlacesFailure(400,"INVALID_SEARCH","Nhóm hoặc loại địa điểm chưa hợp lệ.");
        return selected;
    }
    public PlacesController.Result search(Long user, PlacesController.Search request) {
        if (request==null || !Boolean.TRUE.equals(request.consent()) || request.latitude()==null || request.longitude()==null ||
                !Double.isFinite(request.latitude()) || !Double.isFinite(request.longitude()) || Math.abs(request.latitude())>90 ||
                Math.abs(request.longitude())>180 || request.radiusMeters()==null || request.radiusMeters()<100 || request.radiusMeters()>5000 ||
                request.category()==null || request.mode()==null)
            throw new PlacesFailure(400,"INVALID_SEARCH","Cần vị trí hợp lệ và đồng ý chia sẻ trước khi tìm.");
        List<String> categories=categories(request.mode(),request.category());
        if (key==null || key.isBlank()) throw new PlacesFailure(503,"PLACES_NOT_CONFIGURED","Chưa cấu hình GEOAPIFY_API_KEY ở backend. Chưa có yêu cầu nào gửi tới Geoapify.");
        budget.acquire(user);
        try {
            byte[] body=json.writeValueAsBytes(Map.of("categories",categories,"limit",20,"lang","vi",
                "filter",Map.of("type","circle","lat",request.latitude(),"lon",request.longitude(),"radius",request.radiusMeters()),
                "bias",Map.of("type","proximity","lat",request.latitude(),"lon",request.longitude())));
            JsonNode response=json.readTree(client.search(key,body));
            if (!response.path("type").asString().equals("FeatureCollection") || !response.path("features").isArray())
                throw new PlacesFailure(502,"INVALID_PROVIDER_RESPONSE","Dịch vụ địa điểm trả dữ liệu không hợp lệ.");
            List<PlacesController.Place> places=new ArrayList<>(); Set<String> ids=new HashSet<>();
            for (JsonNode feature:response.path("features")) {
                JsonNode p=feature.path("properties"), geometry=feature.path("geometry"), c=geometry.path("coordinates");
                if (!geometry.path("type").asString().equals("Point") || !c.isArray() || c.size()<2 || !c.get(0).isNumber() || !c.get(1).isNumber()) continue;
                double lon=c.get(0).asDouble(), lat=c.get(1).asDouble();
                if (!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180) continue;
                List<String> labels=new ArrayList<>();
                if (p.path("categories").isArray()) for (JsonNode label:p.path("categories")) labels.add(label.asString());
                if (labels.stream().noneMatch(label -> categories.stream().anyMatch(a -> label.equals(a)||label.startsWith(a+".")))) continue;
                String name=text(p,"name",200);
                if ("restaurant".equals(request.mode()) && name==null) continue;
                String id=text(p,"place_id",512); if (id==null || !ids.add(id)) continue;
                double distance=distance(request.latitude(),request.longitude(),lat,lon);
                if (distance>request.radiusMeters()+1) continue;
                places.add(new PlacesController.Place(id,name,text(p,"formatted",500),lat,lon,
                        labels.stream().limit(10).toList(),Math.round(distance)));
            }
            return new PlacesController.Result(places.stream().sorted(Comparator.comparingLong(PlacesController.Place::distanceMeters)).limit(20).toList(),
                    "Geoapify / OpenStreetMap","STRAIGHT_LINE",20);
        } catch (PlacesFailure safe) { throw safe;
        } catch (Exception ignored) { throw new PlacesFailure(502,"INVALID_PROVIDER_RESPONSE","Dịch vụ địa điểm trả dữ liệu không hợp lệ."); }
    }
    private static String text(JsonNode node,String field,int max) {
        JsonNode value=node.path(field); if (!value.isString() || value.asString().isBlank()) return null;
        String s=value.asString().strip(); return s.substring(0,Math.min(max,s.length()));
    }
    static double distance(double lat1,double lon1,double lat2,double lon2) {
        double dLat=Math.toRadians(lat2-lat1),dLon=Math.toRadians(lon2-lon1);
        double a=Math.pow(Math.sin(dLat/2),2)+Math.cos(Math.toRadians(lat1))*Math.cos(Math.toRadians(lat2))*Math.pow(Math.sin(dLon/2),2);
        return 6371000*2*Math.asin(Math.sqrt(Math.min(1,a)));
    }
}
