-- Online, how many texts the model read each day: for each visitor, and for 'everyone' together.
-- Counting the saved ads and reports instead would miss the deleted ones, the CVs sent again and the failures.
CREATE TABLE model_usage (
    day       DATE     NOT NULL, -- in UTC
    visitor   TEXT     NOT NULL,
    readings  INTEGER  NOT NULL, -- an ad, a CV and a report each count as one
    PRIMARY KEY (day, visitor)
);
