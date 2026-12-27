package com.rolelens.api.job.utilities;

import com.rolelens.api.job.utilities.CvTechnologies.Found;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class CvTechnologiesTest {

    private static final String CV = """
            Backend developer, Go-live manager and head of the back office
            Built REST APIs with Java 21 and Spring Boot, monitored with Grafana
            Moved 12 services to Azure DevOps and Amazon Web Services
            Java, Spring Boot, Spring Cloud, PostgreSQL, Node.js, SAFe
            react quickly to incidents, with docker logs or python scripts""";

    private static Optional<Found> find(String cv, String inAd) {
        return CvText.of(cv).technologies().find(inAd);
    }

    private static Optional<Found> findSimilar(String cv, String inAd) {
        return CvText.of(cv).technologies().findSimilar(inAd);
    }

    // ----- the list of its technologies ------------------------------------

    private static List<String> names(String cv) {
        return CvText.of(cv).technologies().names();
    }

    @Test
    void listsTheTechnologiesAsTheCvWritesThem() {
        assertThat(names(CV)).containsExactly("REST", "Java", "Spring Boot", "Grafana", "Azure DevOps",
                "Amazon Web Services", "Spring Cloud", "PostgreSQL", "Node.js", "SAFe");
    }

    @Test
    void knowsTheUsualNamesInASentence() {
        assertThat(names("""
                Wrote integration tests with JUnit and Testcontainers
                Added Flyway migrations to a WordPress shop
                A step counter for Wear OS, that talks to an Arduino board"""))
                .containsExactly("JUnit", "Testcontainers", "Flyway", "WordPress", "Wear OS", "Arduino");
    }

    @Test
    void readsTheNamesInBracketsAndAroundSlashes() {
        assertThat(names("Vue.js (TypeScript), HTML / CSS, GitLab CI/CD\nTDD (JUnit), Agile (Scrum), Python3"))
                .containsExactly("Vue.js", "TypeScript", "HTML", "CSS", "GitLab CI/CD", "TDD", "JUnit", "Agile", "Scrum",
                        "Python3");
    }

    @Test
    void leavesOutTheTitlesOfTheLists() {
        assertThat(names("Programming languages: Java\nMonitoring: Grafana\nCloud: AWS\nJava framework: Spring"))
                .containsExactly("Java", "Grafana", "AWS", "Spring");
        assertThat(names("Looking for a role on an AI product, in Java")).containsExactly("Java");
    }

    @ParameterizedTest(name = "\"{0}\" and \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "REST APIs                   | API REST",
            "Node.js                     | NodeJS",
            "Postgres                    | PostgreSQL",
            "Behavior-Driven Development | BDD",
            "HTML/CSS                    | CSS, HTML",
            "Angular (NgRx)              | NgRx, Angular",
            "Analyse numérique           | analyse numerique",
            "design patterns             | design pattern",
            "Docker (notions)            | Docker",
            "Débutant                    | Bases",
    })
    void knowsWhenTwoNamesAreTheSameSkills(String one, String other) {
        assertThat(CvTechnologies.skillsIn(one, false)).isEqualTo(CvTechnologies.skillsIn(other, false));
        assertThat(CvTechnologies.skillsIn(one, true)).isEqualTo(CvTechnologies.skillsIn(other, true));
    }

    @ParameterizedTest(name = "\"{0}\" and \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "Java                              | JavaScript",
            "Spring                            | Spring Boot",
            "GitLab                            | GitLab CI",
            "Docker                            | Docker Compose",
            "analyse numérique                 | analyse financière",
            "web services GraphQL              | GraphQL",
            "Kafka Streams                     | Kafka",
            "XML (SVG, RSS)                    | XML",
            "Java (streams)                    | Java",
            "machine learning with Python      | Python",
            "object-oriented programming (C++) | C++",
    })
    void knowsWhenTheyAreNot(String one, String other) {
        assertThat(CvTechnologies.skillsIn(one, false)).isNotEqualTo(CvTechnologies.skillsIn(other, false));
        assertThat(CvTechnologies.skillsIn(one, true)).isNotEqualTo(CvTechnologies.skillsIn(other, true));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @CsvSource(delimiter = '|', value = {
            "Gradle files              | Gradle",
            "nested SQL queries        | SQL",
            "shared CI/CD templates    | CI/CD",
            "Java multithreading       | Java",
    })
    void takesTheWordsAroundANameForASkillOnlyInAList(String phrase, String name) {
        assertThat(CvTechnologies.skillsIn(phrase, true)).isEqualTo(CvTechnologies.skillsIn(name, true));
        assertThat(CvTechnologies.skillsIn(phrase, false)).isNotEqualTo(CvTechnologies.skillsIn(name, false));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @CsvSource(delimiter = '|', value = {
            "XML (SVG, RSS)             | XML; SVG; RSS",
            "HTML / CSS                 | HTML; CSS",
            "Cloud (AWS)                | Cloud; AWS",
            "CI/CD                      | CI/CD",
            // a remark isn't a name
            "Consul (service directory) | Consul (service directory)",
            "Docker (notions)           | Docker (notions)",
            "analyse numérique          | analyse numérique",
    })
    void cutsTheNamesThatACvPutsTogether(String skill, String names) {
        assertThat(CvTechnologies.namesIn(skill)).containsExactly(names.split("; "));
    }

    // ----- the names that the CV surely gives ------------------------------

    @ParameterizedTest(name = "\"{0}\"")
    @CsvSource(delimiter = '|', nullValues = "itself", value = {
            // as the ad writes it | the tool that shows it | on the line that starts with
            "Java                               | itself     | Built REST",
            "Java 17+                           | itself     | Built REST",
            "RESTful web services               | itself     | Built REST",
            "PostgreSQL                         | itself     | Java, Spring Boot",
            "NodeJS                             | itself     | Java, Spring Boot",
            "AWS                                | itself     | Moved 12",
            // the ad gives the kind, the CV a tool
            "outils de monitoring               | Grafana    | Built REST",
            "bases de données relationnelles    | PostgreSQL | Java, Spring Boot",
            "un framework Java                  | Spring Boot | Built REST",
            "Cloud public                       | AWS        | Moved 12",
            "Méthodologie Agile                 | SAFe       | Java, Spring Boot",
            // whoever uses Spring Boot uses Spring
            "Spring                             | Spring Boot | Built REST",
    })
    void findsATechnologyInTheCv(String inAd, String tool, String startOfLine) {
        assertThat(find(CV, inAd)).hasValueSatisfying(found -> {
            assertThat(found.tool()).isEqualTo(tool);
            assertThat(found.line()).startsWith(startOfLine);
            assertThat(found.everything()).isTrue();
        });
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "Kubernetes",
            // words that mean something else in this CV, or could
            "Go", "Microsoft Office", "React", "Docker",
            // a name inside a longer one
            "Azure", "un framework JavaScript",
            // no name to look for
            "bases de données"})
    void leavesToTheModelWhatItIsNotSureOf(String inAd) {
        assertThat(find(CV, inAd)).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"Go", "Docker", "C"})
    void takesAWordOfAListForAName(String inAd) {
        assertThat(find("Skills: Java, Go, docker, C/C++", inAd)).isPresent();
        assertThat(find("Skills: calm, go, docker, c", inAd)).isEmpty();
    }

    @Test
    void quotesTheLineThatSaysTheMost() {
        String cv = """
                Kafka, Java, Docker, Python, SQL, Git, Linux, Maven
                Built a billing service with Kafka
                Wrote many other things for the shops of a large company in Java""";

        assertThat(find(cv, "Kafka").orElseThrow().line()).startsWith("Built a billing");
        assertThat(find(cv, "Java").orElseThrow().line()).startsWith("Wrote many");
        assertThat(find(cv, "Java and Kafka").orElseThrow().line()).startsWith("Kafka, Java");
    }

    // ----- the same name or not --------------------------------------------

    @ParameterizedTest(name = "\"{0}\" in the ad is \"{1}\" in the CV")
    @CsvSource(delimiter = '|', value = {
            "Docker                          | docker",
            // spelling
            "Springboot                      | Spring Boot",
            "Spring Boot                     | SpringBoot",
            "ReactJS                         | React",
            "React                           | React.js",
            "Node JS                         | Node.js",
            "Tests unitaires                 | test unitaire",
            // versions
            "Java 21                         | Java",
            "HTML5                           | HTML/CSS",
            "Angular 17+                     | Angular",
            "C++                             | C++17",
            // the words around the name
            "solid knowledge of Java         | Java",
            "Pratique du framework Angular   | Angular",
            "base de données PostgreSQL      | PostgreSQL",
            "Java development                | Java",
            "pipelines CI/CD                 | CI/CD",
            "administration Linux            | Linux",
            "Apache Kafka                    | Kafka",
            "Kafka                           | Apache Kafka",
            "API REST                        | REST APIs",
            // one name among several
            "Hibernate / JPA                 | JPA",
            "Python, Go or Rust              | Go",
            "Python, Go ou Rust              | Rust",
            "Svelte                          | Svelte + TypeScript",
            // other names
            "Postgres                        | PostgreSQL",
            "Kubernetes                      | K8s",
            "JavaScript                      | JS",
            "Amazon Web Services             | AWS",
            "Google Cloud                    | GCP",
            "Java EE                         | J2EE",
            "Microsoft Office                | Pack Office",
            "GitLab CI/CD                    | GitLab CI",
            "REST                            | RESTful APIs",
            "C#                              | C# / .NET",
            // names that the code has never seen
            "Talend                          | Talend",
            "Alteryx Designer                | Alteryx Designer",
            "expérience sur Lotus Notes      | Lotus Notes",
    })
    void recognizesTheSameName(String inAd, String inCv) {
        assertThat(find("Skills: Git, " + inCv, inAd)).hasValueSatisfying(found -> assertThat(found.tool()).isNull());
        assertThat(CvTechnologies.check(inAd, inCv, "the line")).isPresent();
    }

    @ParameterizedTest(name = "\"{0}\" in the ad is not \"{1}\" in the CV")
    @CsvSource(delimiter = '|', value = {
            "Java                  | JavaScript",
            "JavaScript            | Java",
            "Angular               | AngularJS",
            "AngularJS             | Angular",
            "C                     | C++",
            "C#                    | C++",
            "Node.js               | JavaScript",
            "Node.js               | Vue.js",
            "Kubernetes            | OpenShift",
            "Kubernetes            | Docker",
            "Hibernate / JPA       | Spring Boot",
            "SQL                   | NoSQL",
            "NoSQL                 | PostgreSQL",
            "Elasticsearch         | Kafka",
            "Cloud public          | Docker",
            // the CV has only the start of the name
            "React Native          | React",
            "Spring Boot           | Spring",
            "SQL Server            | SQL",
            "GitHub Actions        | GitHub",
            // the CV has the kind, not the tool
            "Google Cloud          | cloud",
            "Amazon Web Services   | web services",
            "Scrum                 | Agile",
            // a name inside a longer one
            "Azure                 | Azure DevOps",
            "cloud                 | Spring Cloud",
            "web services          | Amazon Web Services",
            // a language, not a framework
            "JavaScript frameworks | JavaScript",
    })
    void doesNotMixUpTwoNames(String inAd, String inCv) {
        assertThat(find("Skills: Git, " + inCv, inAd)).isEmpty();
        assertThat(CvTechnologies.check(inAd, inCv, "the line")).isEmpty();
    }

    // ----- a kind and its tools --------------------------------------------

    @ParameterizedTest(name = "\"{1}\" shows \"{0}\"")
    @CsvSource(delimiter = '|', value = {
            "bases NoSQL                          | MongoDB",
            "SQL                                  | MySQL",
            "Cloud public                         | AWS",
            "cloud providers                      | Google Cloud Platform",
            "Linux                                | Debian and Ubuntu",
            "CI/CD                                | GitHub Actions",
            "Infrastructure as Code               | Terraform",
            "IaC                                  | Ansible",
            "conteneurisation                     | Docker",
            "ActiveMQ ou autre outil de messaging | Kafka",
            "message brokers                      | RabbitMQ",
            "Pack Office                          | Word, Excel",
            "CRM                                  | HubSpot",
            "Agile                                | Scrum",
            "frameworks front-end modernes        | React",
            "front-end frameworks                 | Vue.js 3",
            "tests unitaires                      | JUnit",
            "un langage orienté objet             | Java",
            "développement orienté objet          | C#",
            "object-oriented programming          | Python",
            "Java                                 | Java EE",
            "JavaScript                           | TypeScript",
            "Apache Spark                         | PySpark",
    })
    void knowsTheToolsOfTheUsualKinds(String inAd, String inCv) {
        assertThat(find(inCv, inAd)).hasValueSatisfying(found -> assertThat(found.tool()).isNotNull());
        assertThat(CvTechnologies.check(inAd, inCv, "the line")).isPresent();
    }

    @ParameterizedTest(name = "\"{0}\": {1}")
    @CsvSource(delimiter = '|', value = {
            "MySQL         | PostgreSQL",
            "Datadog       | Grafana",
            "Google Cloud  | AWS",
            "GitLab CI/CD  | Azure DevOps",
            "Scrum         | SAFe",
    })
    void findsAnotherToolForTheSameJob(String inAd, String tool) {
        assertThat(findSimilar(CV, inAd)).hasValueSatisfying(found -> {
            assertThat(found.tool()).isEqualTo(tool);
            assertThat(CV).contains(found.line());
        });
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            // the CV has nothing that does the same job
            "Kubernetes", "Salesforce", "Elasticsearch",
            // PostgreSQL and Grafana are of other kinds than MongoDB and Terraform
            "MongoDB", "Terraform",
            // Spring Boot is often used with Hibernate, not instead of it
            "Hibernate",
            // Java doesn't replace Kotlin
            "Kotlin"})
    void doesNotTakeAnyToolForASimilarOne(String inAd) {
        assertThat(findSimilar(CV, inAd)).isEmpty();
    }

    // ----- several names together ------------------------------------------

    @ParameterizedTest(name = "\"{0}\": {1}")
    @CsvSource(delimiter = '|', value = {
            "Java and Spring Boot                  | true",
            "Java, Springboot et Postgres          | true",
            "REST APIs & Docker                    | true",
            "Java and the Spring ecosystem         | true",
            "Java Spring                           | true",
            "Java and SQL databases                | true",
            "Java and Kubernetes                   | false",
            "Docker et Kubernetes                  | false",
            "Java and CI/CD                        | false",
            "Java J2EE                             | false",
            "Java Struts                           | false",
            "Docker/Kubernetes                     | false",
            "Java (Hibernate, Struts)              | false",
            // one of them is enough
            "Kubernetes or Docker                  | true",
            "Java/Kotlin                           | true",
            "MySQL/PostgreSQL                      | true",
            "conteneurs (Docker, Podman)           | true",
            "bases SQL (Oracle, PostgreSQL)        | true",
            "des langages tels que Java et Rust    | true",
    })
    void looksForEveryNameThatTheAdPutsTogether(String inAd, boolean everything) {
        String cv = "Built REST APIs with Java 21 and Spring Boot\nPostgreSQL, Docker";

        assertThat(find(cv, inAd)).hasValueSatisfying(found -> assertThat(found.everything()).isEqualTo(everything));
    }

    // ----- checking what the model quotes ----------------------------------

    @ParameterizedTest(name = "\"{0}\": \"{1}\", everything {2}")
    @CsvSource(delimiter = '|', value = {
            "Go             | Built services in Go     | true",
            "React          | react and webpack        | true",
            "monitoring     | dashboards in grafana    | true",
            "Go and Rust    | Built services in Go     | false",
            // a name that the code doesn't know: the ad has the same words
            "Talend Studio  | Talend                   | true",
    })
    void acceptsWordsThatHoldTheName(String inAd, String quoted, boolean everything) {
        assertThat(CvTechnologies.check(inAd, quoted, "the line")).contains(new Found("the line", null, everything));
    }

    @Test
    void refusesWordsWithoutTheName() {
        assertThat(CvTechnologies.check("Talend Studio", "Informatica", "the line")).isEmpty();
        assertThat(CvTechnologies.check("Go", "Built services in Java", "the line")).isEmpty();
    }

    // ----- is there a name at all? -----------------------------------------

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "Java", "hands-on experience with Docker", "NoSQL databases", "Talend", "Expérience sur Talend", "Power BI",
            "UML", "numpy/pandas", "html and css", "etcd"})
    void seesTheNamesThatAnAdGives(String inAd) {
        assertThat(CvTechnologies.canCompare(inAd)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "bases de données", "Modern Development Tools", "Architecture microservices", "Machine learning",
            "Data pipelines"})
    void seesNoNameInADescription(String inAd) {
        assertThat(CvTechnologies.canCompare(inAd)).isFalse();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "Scrum", "Méthodologies Agile (Scrum, Kanban)", "tests unitaires et CI/CD",
            "Programmation orientée objet (POO)", "solid SQL skills"})
    void seesThatThereIsNothingButNames(String inAd) {
        assertThat(CvTechnologies.isOnlyNames(inAd)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "Scrum ceremonies", "SQL and data modeling", "code reviews, clean interfaces and CI/CD tools",
            "payment systems", "Talend"})
    void seesThatThereIsMoreThanNames(String inAd) {
        assertThat(CvTechnologies.isOnlyNames(inAd)).isFalse();
    }

    @ParameterizedTest(name = "\"{0}\": {1}")
    @CsvSource(delimiter = '|', value = {
            "Kanban                                             | true",
            "engineering practices (TDD, Clean Code)            | true",
            "optimisation des services Ruby                     | true",
            // words of every day, and capital letters that aren't technologies
            "a safe place to go further                         | false",
            "Supervision d'équipe                               | false",
            "première expérience (CDD ou CDI) dans l'IT         | false",
    })
    void seesWhetherADescriptionSurelyGivesAName(String inAd, boolean aName) {
        assertThat(CvTechnologies.hasAKnownName(inAd)).isEqualTo(aName);
    }
}
