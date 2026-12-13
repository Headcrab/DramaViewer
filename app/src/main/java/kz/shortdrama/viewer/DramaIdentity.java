package kz.shortdrama.viewer;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

final class DramaIdentity {
    private DramaIdentity() { }

    static String key(VibeSource.Drama drama) {
        String raw = drama.source + "\u0000" + drama.id + "\u0000" + drama.language;
        return Base64.encodeToString(raw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE);
    }

    static String describe(VibeSource.Drama drama, int total) {
        try {
            return new JSONObject().put("id", drama.id).put("source", drama.source)
                    .put("slug", drama.slug).put("language", drama.language)
                    .put("title", drama.title).put("total", total).toString();
        } catch (JSONException invalid) { throw new IllegalArgumentException(invalid); }
    }

    static VibeSource.Drama parse(String value) {
        try {
            JSONObject row = new JSONObject(value);
            return new VibeSource.Drama(row.getString("id"), row.getString("slug"),
                    row.getString("title"), "", "", row.getString("language"), row.getString("source"));
        } catch (JSONException invalid) { return null; }
    }
}
