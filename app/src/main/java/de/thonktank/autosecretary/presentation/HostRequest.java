package de.thonktank.autosecretary.presentation;

/** A callback names one request. The screen decides which work may be coalesced. */
public abstract class HostRequest<R extends HostRequest<R>> {
    public final String id;

    protected HostRequest(String id) {
        if (id == null || id.isEmpty()) throw new IllegalArgumentException("Request identity is required");
        this.id = id;
    }

    protected abstract boolean sameWorkAs(R other);
}
