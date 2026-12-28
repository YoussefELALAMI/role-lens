package com.rolelens.api.job.service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.util.List;

/**
 * An ad of the eval and what a person thinks of it: one entry of offers.json.
 *
 * @param id      the name of the file with its text: ads/{id}.txt
 * @param verdict null until the person has judged the ad. It isn't compared before that, so that a report
 *                can't change their mind
 * @param missing the must-haves that the CV doesn't show, called "gaps" here, each in a few words of the ad.
 *                Empty when there are none, null when the person didn't look for them
 * @param seen    whether a prompt or a rule was written with this ad in view. It then says less about the
 *                next ad
 */
record EvalOffer(String id, String name, Verdict verdict, List<String> missing, boolean seen) {

    static List<EvalOffer> readAll(Path file, ObjectMapper objectMapper) {
        return objectMapper.readValue(file.toFile(), new TypeReference<>() {
        });
    }
}
