package com.urbanpulse.dto;

import java.util.UUID;

/** Request that either uses an existing incident or creates one, which needs a title. */
public interface NewIncidentTitle {

    UUID getTargetIncidentId();

    String getTitle();
}
