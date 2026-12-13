package kz.shortdrama.viewer;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;

/** Read-only, user-selected local videos. Never interprets a catalog URL as a device file. */
final class EpisodeFiles {
    private static final int READ = Intent.FLAG_GRANT_READ_URI_PERMISSION;
    private static final String[] TYPES = {"video/mp4", "video/webm", "video/x-matroska",
            "video/quicktime", "video/3gpp", "video/x-m4v"};
    private final SharedPreferences values;
    private final ContentResolver resolver;
    private volatile Set<String> granted = Collections.emptySet();

    EpisodeFiles(Context context) {
        values = context.getSharedPreferences("episode_files_v1", Context.MODE_PRIVATE);
        resolver = context.getContentResolver();
        refreshGrants();
    }

    /** Only a grant from the system document picker makes a remembered URI eligible. */
    void refreshGrants() {
        Set<String> readable = new HashSet<>();
        try {
            for (android.content.UriPermission permission : resolver.getPersistedUriPermissions()) {
                if (permission.isReadPermission()) readable.add(permission.getUri().toString());
            }
        } catch (SecurityException unavailable) { readable.clear(); }
        granted = readable;
    }

    static Intent picker() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*").putExtra(Intent.EXTRA_MIME_TYPES, TYPES.clone())
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .addFlags(READ | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    }

    static boolean accepts(Uri uri, String mime) {
        if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null
                || uri.getAuthority().isEmpty() || uri.getUserInfo() != null || mime == null) return false;
        for (String type : TYPES) if (type.equals(mime.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    static String key(VibeSource.Drama drama) {
        String raw = drama.source + "\u0000" + drama.id + "\u0000" + drama.language;
        return Base64.encodeToString(raw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE);
    }

    private static String entry(VibeSource.Drama drama, int number) {
        return "file:" + key(drama) + ":" + number;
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

    List<VibeSource.Drama> titles() {
        List<VibeSource.Drama> result = new ArrayList<>();
        for (String name : values.getAll().keySet()) if (name.startsWith("title:")) {
            VibeSource.Drama drama = parse(values.getString(name, ""));
            if (drama != null && name.equals("title:" + key(drama)) && hasTitle(drama)) result.add(drama);
        }
        result.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        return result;
    }

    boolean hasTitle(VibeSource.Drama drama) {
        return values.contains("title:" + key(drama)) && !index(drama).isEmpty();
    }

    int declared(VibeSource.Drama drama) {
        try {
            int total = new JSONObject(values.getString("title:" + key(drama), "{}")).optInt("total");
            return total >= 1 && total <= EpisodeIndex.MAX ? total : 0;
        } catch (JSONException ignored) { return 0; }
    }

    // A stored total is metadata, never a list of playable episodes. Respect sparse numbers.
    List<VibeSource.Episode> index(VibeSource.Drama drama) {
        if (drama == null || OpenFilms.SOURCE.equals(drama.source)
                || !values.contains("title:" + key(drama))) return Collections.emptyList();
        String prefix = "file:" + key(drama) + ":";
        EpisodeIndex result = new EpisodeIndex();
        for (String name : values.getAll().keySet()) {
            if (!name.startsWith(prefix)) continue;
            try {
                int number = Integer.parseInt(name.substring(prefix.length()));
                if (find(drama, number) != null) result.add(number, false, null);
            } catch (NumberFormatException ignored) { /* Corrupt key: never invent an episode. */ }
        }
        return result.build();
    }

    Uri find(VibeSource.Drama drama, int number) {
        if (drama == null || number <= 0 || number > EpisodeIndex.MAX || OpenFilms.SOURCE.equals(drama.source)) return null;
        String value = values.getString(entry(drama, number), "");
        if (value.isEmpty() || !granted.contains(value)) return null;
        Uri uri = Uri.parse(value);
        return "content".equals(uri.getScheme()) && uri.getAuthority() != null && uri.getUserInfo() == null ? uri : null;
    }

    /** Called off the main thread only after the system picker returns an explicit selection. */
    synchronized void attach(VibeSource.Drama drama, int number, int total, Uri uri) throws IOException {
        if (drama == null || OpenFilms.SOURCE.equals(drama.source) || number < 1 || number > total
                || total > EpisodeIndex.MAX || uri == null || !"content".equals(uri.getScheme())) {
            throw new IOException("Выберите локальный видеофайл");
        }
        if (!accepts(uri, resolver.getType(uri))) throw new IOException("Выберите видео MP4, MKV, MOV или WebM");
        try (AssetFileDescriptor file = resolver.openAssetFileDescriptor(uri, "r")) {
            if (file == null || file.getLength() == 0) throw new IOException("Видео не читается или пустое");
        }
        Uri previous = find(drama, number);
        resolver.takePersistableUriPermission(uri, READ);
        refreshGrants();
        if (!granted.contains(uri.toString())) throw new IOException("Android не сохранил право чтения");
        int size = Math.max(total, declared(drama));
        boolean stored = values.edit().putString(entry(drama, number), uri.toString())
                .putString("title:" + key(drama), describe(drama, size)).commit();
        if (!stored) {
            releaseIfUnused(uri);
            throw new IOException("Не удалось сохранить привязку файла");
        }
        if (previous != null && !previous.equals(uri)) releaseIfUnused(previous);
    }

    synchronized void detach(VibeSource.Drama drama, int number) {
        Uri old = find(drama, number);
        if (old == null) return;
        String name = entry(drama, number);
        String prefix = "file:" + key(drama) + ":";
        boolean hasOther = false;
        for (String key : values.getAll().keySet()) if (!key.equals(name) && key.startsWith(prefix)) hasOther = true;
        SharedPreferences.Editor change = values.edit().remove(name);
        if (!hasOther) change.remove("title:" + key(drama));
        change.apply();
        releaseIfUnused(old);
    }

    private void releaseIfUnused(Uri uri) {
        if (values.getAll().containsValue(uri.toString())) return;
        try { resolver.releasePersistableUriPermission(uri, READ); }
        catch (SecurityException ignored) { /* System grant already expired. */ }
        refreshGrants();
    }
}
