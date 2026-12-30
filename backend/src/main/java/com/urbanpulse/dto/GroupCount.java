package com.urbanpulse.dto;

/** Number of incidents of a group. The name is null when the incidents have no value for it. */
public class GroupCount {

    private String name;
    private long count;

    public GroupCount() {
    }

    public GroupCount(String name, long count) {
        this.name = name;
        this.count = count;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public long getCount() { return count; }
    public void setCount(long count) { this.count = count; }
}
