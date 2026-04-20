package com.qtz.airporteast2.alert.model;

import java.util.ArrayList;
import java.util.List;

public class AlertPageResponse<T> {

    private long total;
    private List<T> items = new ArrayList<>();

    public AlertPageResponse() {
    }

    public AlertPageResponse(long total, List<T> items) {
        this.total = total;
        this.items = items == null ? new ArrayList<>() : new ArrayList<>(items);
    }

    public long getTotal() { return total; }
    public void setTotal(long total) { this.total = total; }
    public List<T> getItems() { return items; }
    public void setItems(List<T> items) {
        this.items = items == null ? new ArrayList<>() : new ArrayList<>(items);
    }
}
