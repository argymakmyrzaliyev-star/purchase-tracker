package kz.narxoz.purchase.client;

import kz.narxoz.purchase.domain.BudgetCheck;
import kz.narxoz.purchase.domain.DownstreamRejected;
import kz.narxoz.purchase.domain.DownstreamUnavailable;
import kz.narxoz.purchase.domain.PurchaseId;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpBudgetCheck implements BudgetCheck {
    private final RestClient client;

    public HttpBudgetCheck(RestClient downstreamClient) { this.client = downstreamClient; }

    private record CheckRequest(java.util.UUID purchaseId) {}

    @Override
    public void check(PurchaseId purchaseId) {
        try {
            client.post().uri("/budget/check").contentType(MediaType.APPLICATION_JSON)
                    .body(new CheckRequest(purchaseId.value())).retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), (request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 429 || status >= 500 || status < 400) {
                            throw new DownstreamUnavailable("downstream unavailable");
                        }
                        throw new DownstreamRejected("downstream rejected the request");
                    }).toBodilessEntity();
        } catch (RestClientException ex) {
            // Never propagate a remote response body, URL or transport exception to logs/API.
            throw new DownstreamUnavailable("downstream unavailable");
        }
    }
}
