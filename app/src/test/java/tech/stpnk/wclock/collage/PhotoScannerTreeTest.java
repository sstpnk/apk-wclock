package tech.stpnk.wclock.collage;

import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19)
public class PhotoScannerTreeTest {
    @Test
    public void kitKatDoesNotCallUnsupportedDocumentTreeApis() {
        assertTrue(new PhotoScanner().scanTree(
                ApplicationProvider.getApplicationContext().getContentResolver(),
                Uri.parse("content://com.android.externalstorage.documents/tree/primary%3APictures")).isEmpty());
    }
}
