package com.emsi.decomind.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.emsi.decomind.R;
import com.emsi.decomind.model.Furniture;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

/** Catalogue REST de démonstration, avec cache durable pour les meubles sélectionnés. */
public final class OnlineCatalog {
    private static final String ENDPOINT = "https://dummyjson.com/products/category/";
    private static final String CACHE = "catalogue_en_ligne";
    private static final int ID_OFFSET = 100000;
    // Conversion illustrative USD -> DH pour le catalogue de démonstration.
    private static final double DEMO_RATE = 10.0;

    private OnlineCatalog() {}

    public static int download(Context context) throws IOException, JSONException {
        JSONArray furniture = request("furniture");
        JSONArray decoration = request("home-decoration");
        int count = furniture.length() + decoration.length();
        if (count == 0) throw new IOException("Catalogue vide");

        // Les prix et références déjà importés restent stables pour les budgets enregistrés.
        synchronized (OnlineCatalog.class) {
            SharedPreferences preferences = context.getSharedPreferences(CACHE, Context.MODE_PRIVATE);
            JSONObject cached = new JSONObject(preferences.getString("products", "{}"));
            importProducts(cached, furniture, false);
            importProducts(cached, decoration, true);
            if (!preferences.edit().putString("products", cached.toString()).commit()) {
                throw new IOException("Enregistrement du catalogue impossible");
            }
        }
        return count;
    }

    private static JSONArray request(String category) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT + category + "?limit=0")
                .openConnection();
        try {
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int size;
                while ((size = in.read(buffer)) != -1) {
                    out.write(buffer, 0, size);
                    if (out.size() > 2_000_000) throw new IOException("Réponse trop grande");
                }
                return new JSONObject(out.toString(StandardCharsets.UTF_8.name())).getJSONArray("products");
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void importProducts(JSONObject cache, JSONArray products, boolean decoration)
            throws JSONException {
        for (int i = 0; i < products.length(); i++) {
            JSONObject data = products.getJSONObject(i);
            int sourceId = data.getInt("id");
            String title = data.getString("title").trim();
            double price = data.getDouble("price");
            if (sourceId <= 0 || sourceId > Integer.MAX_VALUE - ID_OFFSET || title.isEmpty()
                    || !Double.isFinite(price) || price < 0) {
                throw new JSONException("Produit invalide");
            }
            String key = String.valueOf(ID_OFFSET + sourceId);
            if (cache.has(key)) continue;
            JSONObject product = new JSONObject();
            product.put("name", title);
            product.put("category", decoration ? "Décoration" : categoryFor(title));
            product.put("price", Math.round(price * DEMO_RATE));
            product.put("description", data.getString("description"));
            cache.put(key, product);
        }
    }

    private static String categoryFor(String title) {
        String value = title.toLowerCase(Locale.ROOT);
        if (value.contains("sofa") || value.contains("couch")) return "Canapés";
        if (value.contains("table")) return "Tables";
        if (value.contains("chair") || value.contains("stool")) return "Chaises";
        if (value.contains("lamp")) return "Luminaires";
        if (value.contains("cabinet") || value.contains("wardrobe") || value.contains("shelf"))
            return "Rangement";
        return "Mobilier";
    }

    private static int imageFor(String category) {
        switch (category) {
            case "Canapés": return R.drawable.ic_sofa;
            case "Tables": return R.drawable.ic_table;
            case "Chaises": return R.drawable.ic_chair;
            case "Luminaires": return R.drawable.ic_lamp;
            case "Rangement": return R.drawable.ic_storage;
            case "Mobilier": return R.drawable.ic_storage;
            default: return R.drawable.ic_decor;
        }
    }

    public static ArrayList<Furniture> cachedProducts(Context context) {
        ArrayList<Furniture> result = new ArrayList<>();
        String json = context.getSharedPreferences(CACHE, Context.MODE_PRIVATE).getString("products", "{}");
        try {
            JSONObject cache = new JSONObject(json);
            java.util.Iterator<String> keys = cache.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject item = cache.getJSONObject(key);
                String category = item.getString("category");
                result.add(new Furniture(Integer.parseInt(key), item.getString("name"), category,
                        item.getDouble("price"), item.getString("description"), imageFor(category)));
            }
        } catch (JSONException | NumberFormatException e) {
            android.util.Log.w("DecoMind-Catalog", "Cache catalogue illisible", e);
        }
        result.sort((first, second) -> first.getName().compareToIgnoreCase(second.getName()));
        return result;
    }
}
