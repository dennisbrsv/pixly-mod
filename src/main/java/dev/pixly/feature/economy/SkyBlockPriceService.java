package dev.pixly.feature.economy;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Background market price cache pulling official public Hypixel Bazaar v2 prices
 * and NEU Lowest BIN prices (no API key required).
 */
public final class SkyBlockPriceService {
    private static final Logger LOGGER = LoggerFactory.getLogger("SkyBlockPrices");
    private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
    private static final String LBIN_URL = "https://moulberry.codes/lowestbin.json";
    private static final String USER_AGENT = "pixly-skyblock/1.0";

    public record BazaarPrice(double instaBuy, double instaSell, long buyVolume, long sellVolume) {
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Map<String, BazaarPrice> bazaar = new ConcurrentHashMap<>();
    private final Map<String, Double> lowestBin = new ConcurrentHashMap<>();
    private ScheduledExecutorService scheduler;
    private volatile long lastRefreshMs = 0L;

    public void start() {
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "pixly-price-refresh");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(this::refreshAll, 3, 300, TimeUnit.SECONDS);
    }

    public void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    public BazaarPrice bazaarPrice(String skyBlockId) {
        return skyBlockId == null ? null : bazaar.get(skyBlockId);
    }

    public Double lowestBinPrice(String skyBlockId) {
        return skyBlockId == null ? null : lowestBin.get(skyBlockId);
    }

    /**
     * Best single-unit market price (Bazaar insta-sell or Lowest BIN).
     */
    public double bestUnitPrice(String skyBlockId) {
        BazaarPrice bz = bazaarPrice(skyBlockId);
        if (bz != null && bz.instaSell() > 0) {
            return bz.instaSell();
        }
        Double lb = lowestBinPrice(skyBlockId);
        return lb != null ? lb : 0.0;
    }

    public int bazaarCount() {
        return bazaar.size();
    }

    public int lbinCount() {
        return lowestBin.size();
    }

    public long lastRefreshMs() {
        return lastRefreshMs;
    }

    public void refreshAll() {
        try {
            refreshBazaar();
            refreshLowestBin();
            lastRefreshMs = System.currentTimeMillis();
        } catch (Exception e) {
            LOGGER.debug("Price refresh failed: {}", e.getMessage());
        }
    }

    private void refreshBazaar() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(BAZAAR_URL))
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                return;
            }
            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            if (!root.has("products") || !root.get("products").isJsonObject()) {
                return;
            }
            JsonObject products = root.getAsJsonObject("products");
            for (Map.Entry<String, JsonElement> e : products.entrySet()) {
                JsonObject qs = e.getValue().getAsJsonObject().getAsJsonObject("quick_status");
                if (qs == null) {
                    continue;
                }
                double buy = qs.has("buyPrice") ? qs.get("buyPrice").getAsDouble() : 0.0;
                double sell = qs.has("sellPrice") ? qs.get("sellPrice").getAsDouble() : 0.0;
                long buyVol = qs.has("buyMovingWeek") ? qs.get("buyMovingWeek").getAsLong() : 0L;
                long sellVol = qs.has("sellMovingWeek") ? qs.get("sellMovingWeek").getAsLong() : 0L;
                bazaar.put(e.getKey(), new BazaarPrice(buy, sell, buyVol, sellVol));
            }
        } catch (Exception ignored) {
        }
    }

    private void refreshLowestBin() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(LBIN_URL))
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                return;
            }
            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    lowestBin.put(e.getKey(), e.getValue().getAsDouble());
                }
            }
        } catch (Exception ignored) {
        }
    }
}
