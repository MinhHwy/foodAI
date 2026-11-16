package com.foodai.backend.places;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;

@Component
public class GeoapifyClient {
    private final HttpClient client;
    @Autowired public GeoapifyClient() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
    }
    GeoapifyClient(HttpClient client) { this.client=client; }
    public byte[] search(String key, byte[] body) {
        CompletableFuture<HttpResponse<byte[]>> pending=null;
        try {
            HttpRequest request=HttpRequest.newBuilder(URI.create("https://api.geoapify.com/v2/places"))
                    .timeout(Duration.ofSeconds(6)).header("Content-Type","application/json")
                    .header("Accept","application/json").header("x-api-key",key)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            pending=client.sendAsync(request, info -> new LimitedBody());
            // Also bounds full body consumption, not just connection/response headers.
            HttpResponse<byte[]> response=pending.get(6,TimeUnit.SECONDS);
            if (response.statusCode()==429) throw new PlacesFailure(429,"PROVIDER_QUOTA","Nhà cung cấp đã giới hạn lượt tìm. Hãy thử lại sau.");
            if (response.statusCode()==401 || response.statusCode()==403)
                throw new PlacesFailure(503,"PROVIDER_CONFIGURATION","Geoapify từ chối cấu hình key. Liên hệ quản trị viên.");
            if (response.statusCode()!=200) throw new PlacesFailure(502,"PROVIDER_ERROR","Dịch vụ địa điểm đang gặp lỗi.");
            return response.body();
        } catch (TimeoutException timeout) {
            if (pending!=null) pending.cancel(true);
            throw new PlacesFailure(504,"PROVIDER_TIMEOUT","Tìm địa điểm quá thời gian chờ. Hãy thử lại.");
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof HttpTimeoutException)
                throw new PlacesFailure(504,"PROVIDER_TIMEOUT","Tìm địa điểm quá thời gian chờ. Hãy thử lại.");
            throw new PlacesFailure(502,"PROVIDER_ERROR","Chưa kết nối được dịch vụ địa điểm.");
        } catch (InterruptedException interrupted) {
            if (pending!=null) pending.cancel(true);
            Thread.currentThread().interrupt(); throw new PlacesFailure(502,"PROVIDER_ERROR","Yêu cầu tìm địa điểm đã bị gián đoạn.");
        } catch (PlacesFailure safe) { throw safe;
        } catch (Exception ignored) {
            // No cause, raw URI/header/body or provider error text in logs or responses.
            throw new PlacesFailure(502,"PROVIDER_ERROR","Chưa kết nối được dịch vụ địa điểm.");
        }
    }
    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result=new CompletableFuture<>();
        private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        public CompletionStage<byte[]> getBody() { return result; }
        public void onSubscribe(Flow.Subscription value) { subscription=value; value.request(1); }
        public void onNext(List<ByteBuffer> chunks) {
            for (ByteBuffer chunk:chunks) {
                if ((long)bytes.size()+chunk.remaining()>512*1024) {
                    subscription.cancel(); result.completeExceptionally(new IllegalStateException("Response limit")); return;
                }
                byte[] part=new byte[chunk.remaining()]; chunk.get(part); bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        public void onError(Throwable ignored) { result.completeExceptionally(new IllegalStateException("Provider transport error")); }
        public void onComplete() { result.complete(bytes.toByteArray()); }
    }
}
