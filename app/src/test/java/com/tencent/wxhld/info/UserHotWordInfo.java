package com.tencent.wxhld.info;

/** Synthetic host ABI fixture; no actual user entries. */
public class UserHotWordInfo {
    public String words;
    public int kind;

    public UserHotWordInfo(int kind, String words) {
        this.words = words;
        this.kind = kind;
    }
}
