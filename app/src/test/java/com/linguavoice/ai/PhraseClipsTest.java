package com.linguavoice.ai;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class PhraseClipsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final byte[] AUDIO = {2, 3, 5, 7};

    @Test public void voiceBelongsToOneDialectAndPhrase() throws Exception {
        File dir = folder.newFolder("clips");
        PhraseClips.Store store = new PhraseClips.Store(dir);
        File key = store.file("a", "hi/../你好");
        assertEquals(dir, key.getParentFile());
        assertFalse(key.getName().contains("你好"));
        store.prepare();
        Files.write(store.draft.toPath(), AUDIO);
        assertNull(store.read("a", "hi/../你好"));
        store.save(key);
        assertArrayEquals(AUDIO, store.read("a", "hi/../你好"));
        assertNull(store.read("b", "hi/../你好"));
        assertNull(store.read("a", "你好"));
    }

    @Test public void discardedOrBrokenDraftLeavesEarlierClipIntact() throws Exception {
        File dir = folder.newFolder("clips");
        PhraseClips.Store store = new PhraseClips.Store(dir);
        File key = store.file("a", "hello");
        store.prepare();
        Files.write(store.draft.toPath(), AUDIO);
        store.save(key);

        Files.write(store.draft.toPath(), new byte[]{8});
        store.discard();
        assertArrayEquals(AUDIO, store.read("a", "hello"));
        Files.write(store.draft.toPath(), new byte[0]);
        assertThrows(IOException.class, () -> store.save(key));
        Files.write(store.draft.toPath(), new byte[262145]);
        assertThrows(IOException.class, () -> store.save(key));
        PhraseClips.Store reopened = new PhraseClips.Store(dir);
        assertFalse(reopened.draft.exists());
        assertArrayEquals(AUDIO, reopened.read("a", "hello"));

        Files.write(reopened.draft.toPath(), new byte[]{9});
        reopened.save(key);
        assertArrayEquals(new byte[]{9}, reopened.read("a", "hello"));
    }

    @Test public void eraseIncludesDraftAndAllDialectsOnlyInClipFolder() throws Exception {
        File elsewhere = folder.newFile("other.m4a");
        PhraseClips.Store store = new PhraseClips.Store(folder.newFolder("clips"));
        for (String code : new String[]{"a", "b", "c", "d"}) {
            store.prepare();
            Files.write(store.draft.toPath(), AUDIO);
            store.save(store.file(code, "hello"));
        }
        Files.write(store.draft.toPath(), AUDIO);
        assertTrue(store.eraseAll());
        assertFalse(store.draft.exists());
        assertTrue(store.eraseAll());
        for (String code : new String[]{"a", "b", "c", "d"}) assertNull(store.read(code, "hello"));
        assertTrue(elsewhere.exists());
    }
}
