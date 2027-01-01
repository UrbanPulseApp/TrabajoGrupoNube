package com.urbanpulse.context.external.opendata;

import com.urbanpulse.context.entity.UrbanArea;
import com.urbanpulse.context.entity.UrbanAsset;

import java.util.Collection;
import java.util.List;

public final class ParsedDataset {

    private final List<UrbanArea> areas;
    private final List<UrbanAsset> assets;
    private final int rejectedRecords;

    private ParsedDataset(List<UrbanArea> areas, List<UrbanAsset> assets, int rejectedRecords) {
        this.areas = areas;
        this.assets = assets;
        this.rejectedRecords = rejectedRecords;
    }

    public static ParsedDataset ofAreas(Collection<UrbanArea> areas, int rejectedRecords) {
        return new ParsedDataset(List.copyOf(areas), List.of(), rejectedRecords);
    }

    public static ParsedDataset ofAssets(Collection<UrbanAsset> assets, int rejectedRecords) {
        return new ParsedDataset(List.of(), List.copyOf(assets), rejectedRecords);
    }

    public List<UrbanArea> getAreas() {
        return areas;
    }

    public List<UrbanAsset> getAssets() {
        return assets;
    }

    public int getValidRecords() {
        return areas.size() + assets.size();
    }

    public int getRejectedRecords() {
        return rejectedRecords;
    }
}
