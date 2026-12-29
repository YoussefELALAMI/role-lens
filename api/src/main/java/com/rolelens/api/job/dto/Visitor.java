package com.rolelens.api.job.dto;

/**
 * Whose ads and CV these are. Every lookup needs it: an id alone never gives access to an ad or a CV.
 * <p>
 * Online, each browser has a space of its own, opened by the secret in its cookie. The id is only the
 * fingerprint of that secret, so what is in the database opens nobody's space.
 */
public record Visitor(String id) {

    /** On your own computer there is nobody to keep apart: everything is in one space. */
    public static final Visitor LOCAL = new Visitor("local");
}
