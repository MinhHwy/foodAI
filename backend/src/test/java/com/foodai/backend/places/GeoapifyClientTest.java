package com.foodai.backend.places;

import org.junit.jupiter.api.Test;
import java.net.http.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class GeoapifyClientTest {
    @Test @SuppressWarnings("unchecked") void usesPostAndHeaderNotKeyOrCoordinatesInUrl() throws Exception {
        HttpClient transport=mock(HttpClient.class); HttpResponse<byte[]> response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200); when(response.body()).thenReturn(new byte[0]);
        doReturn(CompletableFuture.completedFuture(response)).when(transport).sendAsync(any(),any());
        new GeoapifyClient(transport).search("QA-only-key",new byte[]{'{','}'});
        var capture=org.mockito.ArgumentCaptor.forClass(HttpRequest.class); verify(transport).sendAsync(capture.capture(),any());
        var req=capture.getValue(); assertEquals("POST",req.method());
        assertEquals("https://api.geoapify.com/v2/places",req.uri().toString());
        assertEquals("QA-only-key",req.headers().firstValue("x-api-key").orElseThrow());
        assertTrue(req.timeout().orElseThrow().toSeconds()<=6);
    }
    @Test void convertsTimeoutAndNetworkErrorsWithoutCauseDetails() throws Exception {
        HttpClient transport=mock(HttpClient.class);
        doReturn(CompletableFuture.failedFuture(new HttpTimeoutException("private data"))).when(transport).sendAsync(any(),any());
        var client=new GeoapifyClient(transport);
        assertEquals(504,assertThrows(PlacesFailure.class,()->client.search("QA",new byte[0])).status);
        doReturn(CompletableFuture.failedFuture(new java.io.IOException("private key/coordinates"))).when(transport).sendAsync(any(),any());
        var error=assertThrows(PlacesFailure.class,()->client.search("QA",new byte[0]));
        assertNull(error.getCause()); assertFalse(error.getMessage().contains("private"));
    }
    @Test @SuppressWarnings("unchecked") void mapsUpstreamStatuses() throws Exception {
        HttpClient transport=mock(HttpClient.class); HttpResponse<byte[]> response=mock(HttpResponse.class);
        doReturn(CompletableFuture.completedFuture(response)).when(transport).sendAsync(any(),any());
        for(int status:new int[]{401,403,429,500}) {
            when(response.statusCode()).thenReturn(status);
            int expected=status==429?429:status<500?503:502;
            assertEquals(expected,assertThrows(PlacesFailure.class,()->new GeoapifyClient(transport).search("QA",new byte[0])).status);
        }
    }
    @Test @SuppressWarnings("unchecked") void totalBodyDeadlineCancelsStalledTransport() throws Exception {
        HttpClient transport=mock(HttpClient.class); CompletableFuture<HttpResponse<byte[]>> stalled=mock(CompletableFuture.class);
        doReturn(stalled).when(transport).sendAsync(any(),any());
        when(stalled.get(6,TimeUnit.SECONDS)).thenThrow(new TimeoutException());
        assertEquals(504,assertThrows(PlacesFailure.class,()->new GeoapifyClient(transport).search("QA",new byte[0])).status);
        verify(stalled).cancel(true);
    }
}
