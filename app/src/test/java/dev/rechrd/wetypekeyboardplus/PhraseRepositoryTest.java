package dev.rechrd.wetypekeyboardplus;

import com.tencent.wetype.plugin.hld.model.i0;
import com.tencent.wxhld.info.UserHotWordInfo;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class PhraseRepositoryTest {
    private PhraseRepository repository;

    @Before
    public void setup() {
        i0.a.initialized = true;
        i0.a.missingStats = false;
        i0.a.resetCalls = 0;
        i0.a.pageCalls = 0;
        i0.a.records = new UserHotWordInfo[0];
        repository = new PhraseRepository(getClass().getClassLoader());
    }

    @Test
    public void loadsExactHostAbiRankOrderInFiftyItemPages() {
        i0.a.records = new UserHotWordInfo[103];
        for (int i = 0; i < i0.a.records.length; i++) {
            i0.a.records[i] = new UserHotWordInfo(0, "synthetic " + i);
        }
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertTrue(load.next());
        assertEquals(1, i0.a.pageCalls);
        assertTrue(load.next());
        assertFalse(load.next());
        assertTrue(load.successful());
        assertEquals(3, i0.a.pageCalls);
        assertEquals(103, load.entries().size());
        for (int i = 0; i < 103; i++) {
            assertEquals("synthetic " + i, load.entries().get(i).text);
        }
        assertEquals(0, i0.a.resetCalls);
    }

    @Test
    public void originalTextIsNeverChangedAndImagePayloadIsNotRetained() {
        String text = "  sample\n第二行 👋  ";
        i0.a.records = new UserHotWordInfo[]{
                new UserHotWordInfo(0, text),
                new UserHotWordInfo(1, "synthetic image metadata"),
                new UserHotWordInfo(8, "synthetic unknown data"),
                new UserHotWordInfo(0, "")
        };
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertFalse(load.next());
        assertTrue(load.successful());
        assertEquals(text, load.entries().get(0).text);
        assertTrue(load.entries().get(0).selectable());
        for (int i = 1; i < 4; i++) {
            assertFalse(load.entries().get(i).selectable());
            assertNull(load.entries().get(i).text);
        }
    }

    @Test
    public void initializedZeroCountIsDifferentFromUnavailable() {
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertFalse(load.next());
        assertTrue(load.successful());
        assertTrue(load.entries().isEmpty());
        assertEquals(0, i0.a.pageCalls);
        i0.a.initialized = false;
        PhraseRepository.LoadSession unready = repository.beginLoad();
        assertFalse(unready.next());
        assertFalse(unready.successful());
        assertTrue(unready.entries().isEmpty());
    }

    @Test
    public void nullStatsAreUnavailableNotAnEmptyList() {
        i0.a.missingStats = true;
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertFalse(load.next());
        assertFalse(load.successful());
        assertEquals(0, i0.a.pageCalls);
    }

    @Test
    public void missingHostClassIsUnavailableNotAnEmptyList() {
        PhraseRepository.LoadSession load =
                new PhraseRepository(new ClassLoader(null) {}).beginLoad();
        assertFalse(load.next());
        assertFalse(load.successful());
    }

    @Test
    public void ifCountChangesWhilePagingDoNotRenderAPartialList() {
        i0.a.records = new UserHotWordInfo[51];
        Arrays.fill(i0.a.records, new UserHotWordInfo(0, "synthetic"));
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertTrue(load.next());
        i0.a.records = new UserHotWordInfo[52];
        Arrays.fill(i0.a.records, new UserHotWordInfo(0, "synthetic"));
        assertFalse(load.next());
        assertFalse(load.successful());
        assertTrue(load.entries().isEmpty());
    }

    @Test
    public void shortPageIsUnavailableNotAnApparentlyCompleteList() {
        PhraseRepository.LoadSession load = new PhraseRepository.LoadSession(
                new PhraseRepository.Reader() {
                    public int count() { return 2; }
                    public List<PhraseRepository.Entry> page(int offset, int limit) {
                        return List.of(new PhraseRepository.Entry(0, "one synthetic entry"));
                    }
                });
        assertFalse(load.next());
        assertFalse(load.successful());
        assertTrue(load.entries().isEmpty());
    }

    @Test
    public void malformedNullRecordIsUnavailable() {
        i0.a.records = new UserHotWordInfo[]{null};
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertFalse(load.next());
        assertFalse(load.successful());
    }

    @Test
    public void cancellationStopsFurtherHostCallsAndReleasesResult() {
        i0.a.records = new UserHotWordInfo[60];
        Arrays.fill(i0.a.records, new UserHotWordInfo(0, "synthetic"));
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertTrue(load.next());
        load.cancel();
        assertFalse(load.next());
        assertEquals(1, i0.a.pageCalls);
        assertFalse(load.successful());
        assertTrue(load.entries().isEmpty());
    }

    @Test
    public void nativeCompositionResetOnlyAtExplicitCommitPreparation() throws Exception {
        i0.a.records = new UserHotWordInfo[]{new UserHotWordInfo(0, "synthetic")};
        PhraseRepository.LoadSession load = repository.beginLoad();
        assertFalse(load.next());
        assertEquals(0, i0.a.resetCalls);
        repository.clearComposition();
        assertEquals(1, i0.a.resetCalls);
    }

    @Test
    public void selectionSkipsNonTextRowsAndNeverChangesUnderlyingRank() {
        List<FloatingPanelItem> items = new ArrayList<>();
        for (int i : new int[]{1, 0, 1, 0, 8}) {
            items.add(FloatingPanelItem.phrase(new PhraseRepository.Entry(i, "synthetic")));
        }
        assertEquals(1, FloatingPanelItem.firstSelectable(items));
        assertEquals(3, FloatingPanelItem.moveSelection(items, 1, 1));
        assertEquals(3, FloatingPanelItem.moveSelection(items, 3, 1));
        assertEquals(1, FloatingPanelItem.moveSelection(items, 3, -1));
        assertEquals(1, FloatingPanelItem.moveSelection(items, 1, -1));
        assertTrue(items.get(1).segmentKeys().isEmpty());
        assertNull(items.get(1).clipboard);
        assertEquals(-1, FloatingPanelItem.firstSelectable(List.of(items.get(0), items.get(2))));
        assertEquals(-1, FloatingPanelItem.firstSelectable(List.of()));
    }

    @Test
    public void clipboardAdapterKeepsActualRecordAndSelectionBehavior() {
        ClipboardRepository.Record first = new ClipboardRepository.Record(
                new Object(), 42L, 1000L, "clipboard synthetic", List.of("token"));
        ClipboardRepository.Record second = new ClipboardRepository.Record(
                new Object(), 43L, 2000L, "another synthetic", List.of());
        List<FloatingPanelItem> rows = List.of(FloatingPanelItem.clipboard(first),
                FloatingPanelItem.clipboard(second));
        assertSame(first, rows.get(0).clipboard);
        assertEquals(first.content, rows.get(0).displayText());
        assertSame(first.keyInfo, rows.get(0).segmentKeys());
        assertNull(rows.get(0).phrase);
        assertEquals(0, FloatingPanelItem.firstSelectable(rows));
        assertEquals(1, FloatingPanelItem.moveSelection(rows, 0, 1));
        assertEquals(1, FloatingPanelItem.moveSelection(rows, 1, 1));
        assertEquals(0, FloatingPanelItem.moveSelection(rows, 1, -1));
    }
}
