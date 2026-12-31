package com.tencent.wetype.plugin.hld.model;

import com.tencent.wxhld.info.UserHotWordInfo;
import com.tencent.wxhld.info.UserHotWordStats;
import java.util.Arrays;

/** Synthetic implementation with the exact verified WeType 4.0.2 API signatures. */
public class i0 {
    public static final i0 a = new i0();

    public boolean initialized;
    public boolean missingStats;
    public int resetCalls;
    public int pageCalls;
    public UserHotWordInfo[] records = new UserHotWordInfo[0];

    public boolean t3() {
        return initialized;
    }

    public UserHotWordStats Z2() {
        if (missingStats) {
            return null;
        }
        UserHotWordStats stats = new UserHotWordStats();
        stats.total_cnt = records.length;
        return stats;
    }

    public UserHotWordInfo[] Y2(int offset, int limit) {
        pageCalls++;
        return Arrays.copyOfRange(records, offset, Math.min(records.length, offset + limit));
    }

    public void a5() {
        resetCalls++;
    }
}
