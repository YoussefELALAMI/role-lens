package com.rolelens.api.job.utilities;

import com.rolelens.api.job.dto.CvDate;
import com.rolelens.api.job.dto.CvProfile.Experience;
import com.rolelens.api.job.utilities.JobLines.Place;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobLinesTest {

    private static Experience job(String title, String employer, String start, String end) {
        return new Experience(title, employer, CvDate.parse(start), end == null ? null : CvDate.parse(end));
    }

    private static final Experience WEB = job("Web developer", "Example Corp", "2022-03", null);
    private static final Experience COOK = job("Cook", "Sample Bistro", "2018", "2021");

    @Test
    void goesFromTheTitleToTheNextJobThenToTheNextSection() {
        JobLines jobs = JobLines.in(CvText.of("""
                Jane Doe, web developer
                Experience
                Web developer, Example Corp, March 2022 - present
                Built the booking pages with Vue.js
                Cook, Sample Bistro, 2018 - 2021
                Prepared 80 meals a day
                Technical skills
                Vue.js, Python
                """), List.of(WEB, COOK));

        assertThat(jobs.of(WEB)).contains(new Place(3, 4));
        assertThat(jobs.of(COOK)).contains(new Place(5, 6));
    }

    @Test
    void findsTheDatesOnALineOfTheirOwnBeforeTheTitleOrAfterIt() {
        JobLines before = JobLines.in(CvText.of("""
                Mars 2022 - aujourd'hui
                Web developer
                Example Corp, Lyon
                Pages en Vue.js
                2018 - 2021
                Cook, Sample Bistro
                FORMATION
                """), List.of(WEB, COOK));
        JobLines after = JobLines.in(CvText.of("""
                Web developer
                Example Corp
                Lyon, France
                03/2022 - today
                Pages in Vue.js
                Cook
                Sample Bistro
                2018 - 2021
                Education
                """), List.of(WEB, COOK));

        assertThat(before.of(WEB)).contains(new Place(1, 4));
        assertThat(before.of(COOK)).contains(new Place(5, 6));
        assertThat(after.of(WEB)).contains(new Place(1, 5));
        assertThat(after.of(COOK)).contains(new Place(6, 8));
    }

    @Test
    void tellsTwoJobsWithTheSameTitleApart() {
        Experience first = job("Developer", null, "2018", "2020");
        Experience second = job("Developer", null, "2020", "2023");

        JobLines jobs = JobLines.in(CvText.of("""
                Developer, 2020 - 2023
                Java services
                Developer, 2018 - 2020
                PHP pages
                Languages
                """), List.of(second, first));

        assertThat(jobs.of(second)).contains(new Place(1, 2));
        assertThat(jobs.of(first)).contains(new Place(3, 4));
    }

    @Test
    void findsTheJobByItsEmployerWhenItsTitleIsWrittenInAnotherWay() {
        Experience job = job("Développeuse full stack", "Exemple Santé", "2021-09", "2023-08");

        assertThat(JobLines.in(CvText.of("""
                Exemple Santé, développeuse (full-stack), 09/21 - 08/23
                Écrans de suivi en Angular
                Compétences
                """), List.of(job)).of(job)).contains(new Place(1, 2));
    }

    @Test
    void ignoresTheSummary() {
        assertThat(JobLines.in(CvText.of("""
                Web developer since 2022, after four years as a cook.
                Python, Java and Vue.js.
                Web developer, Example Corp, March 2022 - present
                Vue.js
                Projects
                """), List.of(WEB)).of(WEB)).contains(new Place(3, 4));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // it would take in the skills
            "Web developer, Example Corp, March 2022 - present\nVue.js\nMy toolbox\nPython, Java",
            // twice, and as clear both times
            "Web developer, Example Corp, 2022\nWeb developer, Example Corp, 2022\nVue.js\nSkills",
            // its first year isn't there
            "Web developer, Example Corp\nVue.js\nSkills",
            // its title and its employer aren't there
            "Webmaster, since March 2022\nVue.js\nSkills",
    })
    void saysNothingAboutAJobThatIsNotClear(String cv) {
        assertThat(JobLines.in(CvText.of(cv), List.of(WEB)).of(WEB)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SKILLS", "Compétences techniques", "Projets personnels", "Centres d'intérêt",
            "Education and certifications", "• Langues :"})
    void stopsAtASection(String title) {
        assertThat(JobLines.in(CvText.of("Cook, Sample Bistro, 2018 - 2021\nMeals\n" + title + "\nPython"),
                List.of(COOK)).of(COOK)).contains(new Place(1, 2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Formation des nouveaux", "Languages: Java, SQL", "Projects for three customers"})
    void doesNotStopAtALineThatOnlyStartsLikeOne(String line) {
        assertThat(JobLines.in(CvText.of("Cook, Sample Bistro, 2018 - 2021\n" + line + "\nMeals\nSkills"),
                List.of(COOK)).of(COOK)).contains(new Place(1, 3));
    }
}
