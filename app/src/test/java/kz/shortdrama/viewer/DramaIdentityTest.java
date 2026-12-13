package kz.shortdrama.viewer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DramaIdentityTest {
    @Test public void serializationRoundTripPreservesEditionIdentity() {
        VibeSource.Drama original = new VibeSource.Drama("abc", "slug", "Сериал", "", "", "ru", "reelshort");
        VibeSource.Drama copy = DramaIdentity.parse(DramaIdentity.describe(original, 70));
        assertNotNull(copy);
        assertEquals(DramaIdentity.key(original), DramaIdentity.key(copy));
        assertNotEquals(DramaIdentity.key(original), DramaIdentity.key(
                new VibeSource.Drama("abc", "slug", "Сериал", "", "", "en", "reelshort")));
        assertNotEquals(DramaIdentity.key(original), DramaIdentity.key(
                new VibeSource.Drama("other", "slug", "Сериал", "", "", "ru", "reelshort")));
        assertNull(DramaIdentity.parse("{"));
    }
}
