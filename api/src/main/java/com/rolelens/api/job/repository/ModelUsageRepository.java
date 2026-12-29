package com.rolelens.api.job.repository;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;

/**
 * How many texts the model read each day. Written in SQL, unlike the other repositories: looking at a count and
 * adding to it must be one step, and Spring Data has no method name for that.
 */
@Repository
public class ModelUsageRepository {

    private final JdbcClient database;

    public ModelUsageRepository(JdbcClient database) {
        this.database = database;
    }

    /**
     * Adds one reading to a count, unless it has reached its limit. Two requests at the same moment can't both
     * take the last one: the second waits for the first, then sees the new count.
     *
     * @return false when the limit is reached; the count is unchanged then
     */
    public boolean addOne(LocalDate day, String visitor, int limit) {
        if (limit < 1) {
            return false;
        }
        return database.sql("""
                        INSERT INTO model_usage AS today (day, visitor, readings) VALUES (:day, :visitor, 1)
                        ON CONFLICT (day, visitor) DO UPDATE SET readings = today.readings + 1
                        WHERE today.readings < :limit
                        """)
                .param("day", day)
                .param("visitor", visitor)
                .param("limit", limit)
                .update() == 1;
    }

    public void deleteBefore(LocalDate day) {
        database.sql("DELETE FROM model_usage WHERE day < :day").param("day", day).update();
    }
}
