package dev.rechrd.wetypekeyboardplus;

import java.util.Collections;
import java.util.List;

/** A shared floating-list row, without substituting fake clipboard records for phrases. */
final class FloatingPanelItem {
    final ClipboardRepository.Record clipboard;
    final PhraseRepository.Entry phrase;

    private FloatingPanelItem(ClipboardRepository.Record clipboard, PhraseRepository.Entry phrase) {
        this.clipboard = clipboard;
        this.phrase = phrase;
    }

    static FloatingPanelItem clipboard(ClipboardRepository.Record record) {
        return new FloatingPanelItem(record, null);
    }

    static FloatingPanelItem phrase(PhraseRepository.Entry entry) {
        return new FloatingPanelItem(null, entry);
    }

    boolean selectable() {
        return clipboard != null || phrase != null && phrase.selectable();
    }

    String displayText() {
        return clipboard != null ? clipboard.content : phrase.displayText();
    }

    List<String> segmentKeys() {
        return clipboard == null ? Collections.emptyList() : clipboard.keyInfo;
    }

    static int firstSelectable(List<FloatingPanelItem> items) {
        return moveSelection(items, -1, 1);
    }

    static int moveSelection(List<FloatingPanelItem> items, int current, int delta) {
        if (delta == 0) {
            return current;
        }
        int step = delta > 0 ? 1 : -1;
        for (int i = current + step; i >= 0 && i < items.size(); i += step) {
            if (items.get(i).selectable()) {
                return i;
            }
        }
        return current;
    }
}
