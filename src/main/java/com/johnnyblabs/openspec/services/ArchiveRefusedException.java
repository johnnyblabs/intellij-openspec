package com.johnnyblabs.openspec.services;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/** An archive the OpenSpec CLI (or the plugin's own archive) refused, with OpenSpec's reason and suggested fix. */
public final class ArchiveRefusedException extends IOException {
    private final @Nullable String fix;
    private final @Nullable String code;
    private final @Nullable String lead;
    private final @Nullable String hint;

    public ArchiveRefusedException(String message, @Nullable String fix) {
        this(message, fix, null);
    }

    /** A refusal with OpenSpec's {@code status[].code} (for example {@code archive_target_exists}). */
    public ArchiveRefusedException(String message, @Nullable String fix, @Nullable String code) {
        this(message, fix, code, null, null);
    }

    private ArchiveRefusedException(String message, @Nullable String fix, @Nullable String code,
                                    @Nullable String lead, @Nullable String hint) {
        super(message);
        this.fix = fix;
        this.code = code;
        this.lead = lead;
        this.hint = hint;
    }

    /** The code OpenSpec gave the refusal (the plugin's own archive uses OpenSpec's), or {@code null} when there is none. */
    public @Nullable String code() {
        return code;
    }

    /**
     * This refusal with the plugin's own words around OpenSpec's: {@code lead} before them (the consequence, such as
     * specs written before the refusal) and {@code hint} after (what to do next). OpenSpec's message and fix stay as
     * they are, and keep their place between the two.
     */
    public ArchiveRefusedException withPluginText(@Nullable String lead, @Nullable String hint) {
        ArchiveRefusedException copy = new ArchiveRefusedException(getMessage(), fix, code, lead, hint);
        copy.initCause(this);
        copy.markerOffer = markerOffer;
        return copy;
    }

    private transient volatile @Nullable RetireMarkerFix.Offer markerOffer;

    /** The offer to add the retirement marker, decided off the UI thread after the refusal; {@code null} for none. */
    public @Nullable RetireMarkerFix.Offer markerOffer() {
        return markerOffer;
    }

    void markerOffer(@Nullable RetireMarkerFix.Offer offer) {
        this.markerOffer = offer;
    }

    public @Nullable String fix() {
        return fix;
    }

    /** The plugin's lead, then the reason, the fix when there is one, and the plugin's hint, for a notification. */
    public String describe() {
        StringBuilder s = new StringBuilder();
        if (lead != null && !lead.isBlank()) s.append(lead).append(' ');
        s.append(getMessage());
        if (fix != null && !fix.isBlank()) s.append(' ').append(fix);
        if (hint != null && !hint.isBlank()) s.append(' ').append(hint);
        return s.toString();
    }
}
