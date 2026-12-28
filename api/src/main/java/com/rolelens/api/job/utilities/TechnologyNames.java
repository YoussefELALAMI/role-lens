package com.rolelens.api.job.utilities;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * What the code knows about the names of technologies: which ones are the same, which tools are of the
 * same kind, and how to find them in a text. "Springboot" is "Spring Boot", "Java" isn't "JavaScript",
 * and MongoDB is a NoSQL database, whatever the model says.
 */
final class TechnologyNames {

    // ----- what the code knows ---------------------------------------------

    /** Other names and spellings. "ReactJS", "React.js" and "React" need no line here. */
    private static final Map<String, String> OTHER_NAMES = Map.ofEntries(
            Map.entry("JS", "JavaScript"),
            Map.entry("ECMAScript", "JavaScript"),
            Map.entry("ES6", "JavaScript"),
            Map.entry("TS", "TypeScript"),
            Map.entry("Golang", "Go"),
            Map.entry("C Sharp", "C#"),
            Map.entry("DotNet", ".NET"),
            Map.entry("Java SE", "Java"),
            Map.entry("JEE", "J2EE"),
            Map.entry("Java EE", "J2EE"),
            Map.entry("Jakarta EE", "J2EE"),
            Map.entry("RESTful", "REST"),
            Map.entry("Postgres", "PostgreSQL"),
            Map.entry("MS SQL", "SQL Server"),
            Map.entry("MS SQL Server", "SQL Server"),
            Map.entry("K8s", "Kubernetes"),
            Map.entry("GitLab CI/CD", "GitLab CI"),
            Map.entry("Amazon Web Services", "AWS"),
            Map.entry("Google Cloud", "GCP"),
            Map.entry("Google Cloud Platform", "GCP"),
            Map.entry("VS Code", "Visual Studio Code"),
            Map.entry("IA", "AI"),
            Map.entry("Artificial intelligence", "AI"),
            Map.entry("Intelligence artificielle", "AI"),
            Map.entry("Tailwind CSS", "Tailwind"),
            Map.entry("Sonar", "SonarQube"),
            Map.entry("Test-Driven Development", "TDD"),
            Map.entry("Domain-Driven Design", "DDD"),
            Map.entry("Behavior-Driven Development", "BDD"),
            Map.entry("Behaviour-Driven Development", "BDD"));

    /**
     * The usual names that are in no other table. An ad may write them without a capital letter, and in a
     * CV the model misses one at times: nothing else gives them away. Only names that mean nothing else, so
     * neither "Next" nor "Express".
     */
    private static final String MORE_NAMES = String.join(", ",
            // web pages
            "HTML, CSS, Sass, Node.js, NestJS, npm, Yarn, Webpack, ESLint, jQuery, Redux, NgRx, RxJS, Bootstrap",
            "Nuxt, Storybook, WordPress, Drupal, PrestaShop, Webflow, Figma, Photoshop, InDesign, WCAG, RGAA",
            // servers and APIs
            "XML, JSON, YAML, GraphQL, gRPC, Protobuf, WebSocket, OAuth, JWT, LDAP, Swagger, OpenAPI, Postman",
            "NGINX, HAProxy, Traefik, Tomcat, WildFly, JBoss, WebLogic, WebSphere, Keycloak, Flyway, Liquibase",
            "MyBatis, jOOQ, Lombok, MapStruct, Thymeleaf, SQLAlchemy",
            // tests
            "Testcontainers, WireMock, AssertJ, Cucumber, SoapUI, Gatling, JMeter",
            // data
            "NumPy, pandas, scikit-learn, PyTorch, TensorFlow, Keras, OpenCV, LangChain, Jupyter, Matplotlib",
            "Spark, PySpark, Hadoop, Airflow, dbt, Snowflake, BigQuery, Redshift, Databricks, Power BI, Qlik, Looker",
            // running it
            "Helm, etcd, Istio, Vagrant, CloudWatch, Firebase, Heroku, Vercel, Netlify, Cloudflare, Logstash",
            "Splunk, Sentry, OpenTelemetry, VMware, Hyper-V, Proxmox, Citrix, Active Directory, GLPI, Wireshark",
            // phones and machines
            "Android, iOS, Flutter, SwiftUI, UIKit, Jetpack Compose, Xcode, Wear OS, Arduino, Raspberry Pi",
            "FreeRTOS, CMake, MATLAB, Simulink, LabVIEW, VHDL, Verilog, AutoCAD, SolidWorks",
            // work
            "Jira, Confluence, Trello, SharePoint, ServiceNow, SAP, Odoo, VBA, UML, BPMN, ITIL, CQRS, Clean Code",
            "Clean Architecture");

    private static final String LANGUAGES = "Java, Kotlin, Python, JavaScript, TypeScript, PHP, C#, C++, C, "
            + "Objective-C, Go, Rust, Ruby, Scala, Swift";

    /**
     * @param names   what an ad can ask for, all with the same meaning
     * @param tools   what a CV can name to show it
     * @param sameJob whether one of these tools can replace another: Kafka is worth half for RabbitMQ
     */
    private record Kind(List<String> names, List<String> tools, boolean sameJob) {
    }

    /**
     * The model alone isn't enough here: in the trials, it took PostgreSQL for a NoSQL database, and Kafka
     * for something close to Elasticsearch.
     */
    private static final List<Kind> KINDS = List.of(
            sameJob("SQL, relational, relationnelle, RDBMS, SGBDR",
                    "PostgreSQL, MySQL, MariaDB, Oracle, SQL Server, SQLite, H2"),
            sameJob("cloud", "AWS, GCP, Azure, OVH, Scaleway, Oracle Cloud, IBM Cloud"),
            sameJob("CI/CD, CI, CD, continuous integration, intégration continue",
                    "GitLab CI, GitHub Actions, Jenkins, CircleCI, Travis CI, TeamCity, Azure DevOps, Argo CD"),
            sameJob("monitoring, observability, observabilité, supervision",
                    "Datadog, Grafana, Prometheus, Kibana, Zabbix, Nagios, Dynatrace, New Relic"),
            sameJob("messaging, message broker, message queue, broker de messages",
                    "Kafka, RabbitMQ, ActiveMQ, Pulsar, NATS, SQS, IBM MQ"),
            sameJob("container orchestration, orchestration de conteneurs",
                    "Kubernetes, OpenShift, Docker Swarm, Nomad"),
            sameJob("search engine, moteur de recherche", "Elasticsearch, OpenSearch, Solr"),
            sameJob("build tool, outil de build", "Maven, Gradle"),
            sameJob("code hosting", "GitHub, GitLab, Bitbucket"),
            sameJob("end-to-end test, test end-to-end, E2E test, test E2E", "Selenium, Cypress, Playwright"),
            sameJob("Agile", "Scrum, Kanban, SAFe"),
            sameJob("CRM", "Salesforce, HubSpot, Zoho, Pipedrive"),
            sameJob("JPA", "Hibernate, EclipseLink"),
            sameJob("JavaScript framework, framework JavaScript, JS framework, front-end framework, "
                    + "framework front-end, framework front", "React, Angular, Vue.js, Svelte, AngularJS, Ext JS"),
            sameJob("PHP framework, framework PHP", "Symfony, Laravel"),
            sameJob("Python framework, framework Python", "Django, Flask, FastAPI"),
            kind("Java framework, framework Java", "Spring, Spring Boot, Quarkus, Micronaut, Hibernate"),
            kind("unit test, unit testing, test unitaire", "JUnit, TestNG, Mockito, Jest, Vitest, pytest, PHPUnit"),
            kind("NoSQL", "MongoDB, Redis, Cassandra, DynamoDB, Elasticsearch, Couchbase, CouchDB, Neo4j, Firestore"),
            kind("Linux, Unix", "Debian, Ubuntu, Red Hat, RHEL, CentOS, Fedora, Alpine, SUSE"),
            kind("container, containerization, conteneur, conteneurisation", "Docker, Podman, Kubernetes, OpenShift"),
            kind("Infrastructure as Code, IaC", "Terraform, Ansible, Pulumi, CloudFormation"),
            kind("web service, service web", "REST, SOAP"),
            kind("version control, gestion de versions", "Git, SVN, Mercurial"),
            kind("shell", "Bash, Zsh, PowerShell"),
            kind("Office, Pack Office, MS Office, Microsoft Office, bureautique", "Excel, Word, PowerPoint, Outlook"),
            kind("programming language, langage de programmation", LANGUAGES),
            kind("object-oriented, orienté objet, orientée objet, programmation objet, OOP, POO",
                    "Java, Kotlin, C#, C++, Python, PHP, Ruby, TypeScript"),
            // Whoever uses the second one uses the first one too.
            kind("Java", "J2EE"),
            kind("JavaScript", "TypeScript"),
            kind("React", "React Native"),
            kind("Spark", "PySpark"),
            kind("Docker", "Docker Compose, Docker Swarm"),
            kind("GitHub", "GitHub Actions"),
            kind("GitLab", "GitLab CI"),
            kind("Spring", "Spring Boot, Spring MVC, Spring Data, Spring Security, Spring Batch, Spring Cloud"));

    /** More languages that an ad can ask years of. */
    private static final String MORE_LANGUAGES =
            "COBOL, ABAP, Perl, Dart, Groovy, Elixir, Erlang, Haskell, Clojure, Fortran, Lua, Delphi, VBA, MATLAB";

    /**
     * What gives a language away in the lines about a job: nobody works with Django without Python. Only for
     * the years spent with a language. Everywhere else, a technology counts under its own name.
     */
    private static final Map<String, String> SHOWN_BY = Map.ofEntries(
            Map.entry("Java", "Spring, Spring Boot, Spring MVC, Spring Data, Spring Security, Spring Batch, "
                    + "Spring Cloud, Hibernate, JPA, Quarkus, Micronaut"),
            Map.entry("Python", "Django, Flask, FastAPI, PySpark"),
            Map.entry("JavaScript", "React, React Native, Next.js, Angular, AngularJS, Vue.js, Nuxt, Svelte, Ext JS, "
                    + "Node.js, NestJS, jQuery"),
            Map.entry("TypeScript", "Angular, NestJS"),
            Map.entry("React", "Next.js"),
            Map.entry("Vue.js", "Nuxt"),
            Map.entry("Node.js", "NestJS"),
            Map.entry("PHP", "Symfony, Laravel, WordPress, Drupal, PrestaShop"),
            Map.entry("C#", ".NET"),
            Map.entry(".NET", "C#"),
            Map.entry("Swift", "SwiftUI, UIKit"),
            Map.entry("Kotlin", "Jetpack Compose"),
            Map.entry("Dart", "Flutter"));

    /** Years with one of them are worth something for the other. */
    private static final List<String> CLOSE_LANGUAGES = List.of("Java, Kotlin", "JavaScript, TypeScript", "C, C++");

    /** Words around a name: "good knowledge of Java", "CI/CD pipelines", "Apache Kafka". */
    private static final Set<String> ORDINARY_WORDS = Set.of(
            "a", "an", "the", "of", "in", "with", "to", "on", "for", "as", "such", "like", "at", "least", "one",
            "hands",
            "knowledge", "experience", "expertise", "skill", "mastery", "command", "understanding", "familiarity",
            "fluent", "proficient", "proficiency", "good", "strong", "solid", "advanced", "basic", "working", "modern",
            "tool", "solution", "framework", "library", "language", "database", "environment", "version", "api",
            "technology", "technologie", "ecosystem", "ecosysteme", "stack", "suite", "platform", "plateforme",
            "public", "provider", "fournisseur", "service", "server", "serveur", "cluster", "pipeline", "query",
            "querie", "requete", "application", "app", "web", "software", "logiciel", "microservice", "architecture",
            "development", "developpement", "developer", "developpeur", "engineer", "engineering", "ingenieur",
            "programming", "programmation", "scripting", "script", "design", "conception", "administration",
            "deployment", "deploiement", "streaming", "computing", "test", "testing", "practice", "principle",
            "method", "methode", "methodology", "methodologie", "system", "systeme", "backend", "back", "frontend",
            "front", "end", "fullstack", "full", "core", "equivalent", "similar", "other", "higher",
            "de", "du", "des", "d", "l", "la", "le", "les", "un", "une", "en", "avec", "sur", "comme", "tel", "que",
            "connaissance", "maitrise", "pratique", "utilisation", "notion", "competence", "expert", "avance",
            "avancee",
            "bon", "bonne", "solide", "moderne", "outil", "librairie", "bibliotheque", "langage", "base", "donnee",
            "environnement", "equivalente", "similaire", "autre",
            "apache", "microsoft", "amazon", "hashicorp");

    /** "machine learning with Python" says more than Python does. "Python scripts" doesn't. */
    private static final Set<String> LINKING_WORDS = Set.of(
            "with", "in", "for", "from", "on", "of", "to", "using", "via",
            "avec", "en", "dans", "pour", "sur", "sous", "par", "de", "du", "des", "d");

    /** What "Docker (notions)" and "Go (beginner)" say after the name. */
    private static final Set<String> LEVELS = Set.of(
            "notion", "base", "basic", "beginner", "intermediate", "advanced", "expert",
            "debutant", "intermediaire", "avance", "confirme");

    /**
     * Names that mean something else too, in English or in French: "Go-live", "Office manager", "Chef de
     * projet". In a sentence, seeing one isn't enough.
     */
    private static final Set<String> EVERYDAY_WORDS = Set.of(
            "go", "spring", "swift", "chef", "puppet", "salt", "office", "access", "express", "project", "tableau",
            "tableaux", "vue", "next", "make", "drive", "box", "team", "sage", "shell", "unity", "less", "sketch",
            "segment", "square", "monday", "notion", "net", "cloud", "webservice", "monitoring", "supervision",
            "messaging", "container", "conteneur");

    // ----- how a text is cut -----------------------------------------------

    /** "Java, Spring" and "Hibernate / JPA" are two names; so is "Java and Spring". */
    private static final Pattern SEPARATOR = Pattern.compile(
            "[,;:/|()\\[\\]\\n]|\\s[-–—•·+&]\\s|\\.\\s|\\b(?:ou|or|et|and)\\b", Pattern.CASE_INSENSITIVE);

    /** Between the skills that a CV puts together: "XML (SVG, RSS)", "HTML / CSS". "CI/CD" is one name. */
    private static final Pattern BETWEEN_SKILLS = Pattern.compile("[,;()\\[\\]]|\\s/\\s");

    /** "Python, Go or Rust" and "languages such as Python": one of the names is enough. */
    private static final Pattern ONE_OF =
            Pattern.compile("\\b(?:ou|or|such as|like|e\\.?g|tel(?:s|les?)? que|comme|par exemple)\\b");

    private static final Pattern OPEN_LIST = Pattern.compile(
            "\\b(?:equivalente?s?|similar|similaires?|comparable|or (?:any )?other|or another"
                    + "|ou (?:un |une |d')?autres?|such as|e\\.?g|tel(?:s|les?)? que|par exemple|etc)\\b"
                    + "|\\b(?:languages?|langages?|frameworks?) (?:like|comme)\\b");

    /** "Node.js" and "Node JS" become "Nodejs", one word. */
    private static final Pattern JS_ENDING =
            Pattern.compile("(?<=[\\p{L}\\p{N}])[. ]js\\b", Pattern.CASE_INSENSITIVE);

    /** The 21 of "Java 21". */
    private static final Pattern NUMBER = Pattern.compile("\\p{N}+");

    /** ".NET" and "ASP.NET", which would lose their dot and look like "net". */
    private static final Pattern DOT_NET =
            Pattern.compile("(?<![\\p{L}\\p{N}])(?:ASP)?\\.NET\\b", Pattern.CASE_INSENSITIVE);

    /** The C of "C'est" isn't the language. */
    private static final Pattern ELISION = Pattern.compile("(?<![\\p{L}\\p{N}])\\p{L}['’]");

    /** The version in "HTML5" and "Python3". Not in "S3" or "H2", where it is the name. */
    private static final Pattern VERSION_ENDING = Pattern.compile("(?<=\\p{L}{3})\\p{N}+$");

    /** "Visual Studio Code" is a name of three words. */
    private static final int LONGEST_NAME = 4;

    /** One spelling for each other name. All the names of a kind become the first one. */
    private static final Map<String, String> SAME_NAME = sameNames();

    private static final Set<String> KNOWN = everyName().map(TechnologyNames::nameOf).collect(Collectors.toSet());

    /**
     * Names that a CV can have without giving a skill: "Monitoring" and "Programming languages" are titles
     * of lists there, and "AI" is often what a product does. "SQL" and "Agile" are skills.
     */
    private static final Set<String> NOT_ALWAYS_SKILLS = Stream.concat(Stream.of("AI"),
                    KINDS.stream().map(kind -> kind.names().getFirst())
                            .filter(name -> !Words.cut(name).stream().allMatch(TechnologyNames::hasCapital)))
            .map(TechnologyNames::nameOf)
            .collect(Collectors.toSet());

    /**
     * The languages and the frameworks: they tell one developer's job from another. "Docker" and "Scrum" don't,
     * they are in jobs of every kind.
     */
    private static final Set<String> STACK = Stream.concat(Stream.of(LANGUAGES, MORE_LANGUAGES),
                    SHOWN_BY.entrySet().stream().flatMap(entry -> Stream.of(entry.getKey(), entry.getValue())))
            .flatMap(names -> split(names).stream()).map(TechnologyNames::nameOf).collect(Collectors.toSet());

    /** The ones that nobody takes for another word: "développement java", but not "react quickly". */
    private static final Set<String> CLEAR_IN_LOWER_CASE = namesOf(split(
            "Java, JavaScript, TypeScript, Python, PHP, C#, C++, Kotlin, COBOL, Angular, Symfony, Django"));

    /** "Spring Boot" is one name, not two. "Azure DevOps" isn't Azure, and "Spring Cloud" isn't a cloud. */
    private static final Pattern NAMES_OF_SEVERAL_WORDS = namesOfSeveralWords();

    private TechnologyNames() {
    }

    // ----- names in a text -------------------------------------------------

    /**
     * The names that an ad asks for: the ones the code knows, and the ones that their capital letter gives
     * away. None for "databases" or "machine learning": there is nothing to compare.
     */
    static List<String> askedIn(String inAd) {
        List<String> names = new ArrayList<>();
        for (List<String> part : parts(inAd)) {
            StringBuilder unknown = new StringBuilder();
            for (int i = 0; i < part.size(); i++) {
                if (isUnknownName(part, i)) {
                    // "Power BI" is one name.
                    unknown.append(part.get(i));
                    continue;
                }
                addTo(names, unknown);
                if (isKnown(nameOf(part.get(i)))) {
                    names.add(nameOf(part.get(i)));
                }
            }
            addTo(names, unknown);
        }
        return names.stream().distinct().toList();
    }

    /** The first word of a part always has a capital letter: it counts alone, or before another one. */
    private static boolean isUnknownName(List<String> part, int i) {
        return looksLikeAnUnknownName(part.get(i))
                && (i > 0 || part.size() == 1 || looksLikeAnUnknownName(part.get(1)));
    }

    private static boolean looksLikeAnUnknownName(String word) {
        return hasCapital(word) && !isKnown(nameOf(word)) && !ORDINARY_WORDS.contains(spelling(word));
    }

    /**
     * The languages and the frameworks in what an ad says about a job, in its order. They have a capital letter,
     * or can't be anything else. "Go" and "Spring" only count beside another one: "Java, Spring", but not
     * "Go-to-market".
     */
    static List<String> stackIn(String inAd) {
        List<String> words = stackWordsIn(inAd);
        return words.stream().allMatch(TechnologyNames::isEverydayWord) ? List.of()
                : words.stream().map(TechnologyNames::nameOf).distinct().toList();
    }

    /**
     * The names in a line about a job. For a word like "Go", the capital letter is enough when the ad asks for
     * it: "Services in Go". But "Spring 2024" doesn't show Java.
     */
    static Set<String> inAJob(String cvLine, Collection<String> asked) {
        return Stream.concat(surelyIn(cvLine).stream(), stackWordsIn(cvLine).stream()
                        .filter(word -> !isEverydayWord(word) || asked.contains(nameOf(word)))
                        .map(TechnologyNames::nameOf))
                .collect(Collectors.toSet());
    }

    private static List<String> stackWordsIn(String text) {
        String withDotNet = DOT_NET.matcher(ELISION.matcher(text).replaceAll(" ")).replaceAll("DotNet");
        return parts(withDotNet).stream().flatMap(TechnologyNames::groups)
                .filter(words -> words.stream().allMatch(TechnologyNames::hasCapital)
                        || CLEAR_IN_LOWER_CASE.contains(nameOf(String.join("", words))))
                .map(words -> String.join("", words))
                .filter(word -> isStack(nameOf(word)))
                .toList();
    }

    /** "Scrum" or "unit tests and CI/CD". Not "Scrum ceremonies": there is more to understand than the name. */
    static boolean isOnlyNames(String inAd) {
        return parts(inAd).stream().allMatch(part -> part.stream().anyMatch(word -> isKnown(nameOf(word)))
                && part.stream().allMatch(word -> isKnown(nameOf(word)) || ORDINARY_WORDS.contains(spelling(word))));
    }

    private static void addTo(List<String> names, StringBuilder unknown) {
        if (!unknown.isEmpty()) {
            names.add(nameOf(unknown.toString()));
            unknown.setLength(0);
        }
    }

    /**
     * The names that a line of a CV surely gives. Names have capital letters: "React" is one, "react
     * quickly" isn't. A word alone in a list, next to a name that the code knows, is one too: "Java, Go".
     */
    static Set<String> surelyIn(String cvLine) {
        List<List<String>> parts = parts(cvLine);
        Set<String> names = parts.stream().flatMap(TechnologyNames::groups)
                .filter(words -> words.stream().allMatch(TechnologyNames::hasCapital))
                .filter(words -> words.size() > 1 || !isEverydayWord(words.getFirst()))
                .map(words -> nameOf(String.join("", words)))
                .collect(Collectors.toCollection(HashSet::new));
        if (names.stream().anyMatch(TechnologyNames::isKnown)) {
            parts.stream().filter(part -> part.size() == 1).map(part -> nameOf(part.getFirst())).forEach(names::add);
        }
        return names;
    }

    /** The technologies that a line of a CV surely names and that the code knows, as the line writes them. */
    static List<String> writtenIn(String cvLine) {
        Set<String> names = surelyIn(cvLine).stream()
                .filter(name -> isKnown(name) && !NOT_ALWAYS_SKILLS.contains(name))
                .collect(Collectors.toSet());
        List<MatchResult> words = Words.places(cvLine);
        List<String> written = new ArrayList<>();
        for (int from = 0; from < words.size(); from++) {
            // The longest first: "Spring Boot" isn't "Spring".
            for (int last = Math.min(words.size(), from + LONGEST_NAME) - 1; last >= from; last--) {
                String text = cvLine.substring(words.get(from).start(), words.get(last).end());
                boolean endsWithAVersion = NUMBER.matcher(words.get(last).group()).matches();
                if (!endsWithAVersion && names.contains(nameOf(text))) {
                    written.add(text);
                    from = last;
                    break;
                }
            }
        }
        return written;
    }

    /**
     * The names in what the model gives as one skill: "XML (SVG, RSS)" is three. They have capital letters.
     * "Consul (service directory)" stays as it is: that is a remark, not a name.
     */
    static List<String> namesIn(String skill) {
        List<String> parts = BETWEEN_SKILLS.splitAsStream(skill).map(String::strip)
                .filter(part -> !part.isEmpty()).toList();
        boolean areNames = parts.stream().skip(1)
                .allMatch(part -> Words.cut(part).stream().allMatch(TechnologyNames::hasCapital));
        return areNames ? parts : List.of(skill);
    }

    /**
     * What tells a skill from another one: "REST APIs" and "API REST" are the same, "HTML/CSS" is two, and
     * "Docker (notions)" is only Docker. A name that the code doesn't know is only the same as
     * itself, or as its plural.
     *
     * @param inASentence "Gradle files" is then only Gradle: the other word says what was done with it.
     *                    In the skills section, "Java multithreading" is what the author chose to write
     */
    static Set<String> skillsIn(String name, boolean inASentence) {
        // "CI/CD" is one name: it is only cut when the code doesn't know it.
        Stream<String> parts = isOnlyNames(name) ? Stream.of(name)
                : SEPARATOR.splitAsStream(name).filter(part -> !isLevel(part));
        return parts.flatMap(part -> isOnlyNames(part) || inASentence && isAroundNames(part)
                        ? askedIn(part).stream() : Stream.of(withoutPlurals(part)))
                .collect(Collectors.toSet());
    }

    /** True for an empty part too: it says nothing either. */
    private static boolean isLevel(String part) {
        return Words.of(part).stream().map(TechnologyNames::singular).allMatch(LEVELS::contains);
    }

    private static String withoutPlurals(String part) {
        return Words.of(part).stream().map(TechnologyNames::singular).collect(Collectors.joining(" "));
    }

    /** "Gradle files", "nested SQL queries": a name that the code knows, among everyday words. */
    private static boolean isAroundNames(String text) {
        List<String> words = parts(text).stream().flatMap(List::stream).toList();
        return words.stream().anyMatch(word -> isKnown(nameOf(word)))
                && words.stream().allMatch(word -> isKnown(nameOf(word))
                || !hasCapital(word) && !LINKING_WORDS.contains(Words.plain(word)));
    }

    /** Everything in the text that could be a name. */
    static Set<String> anywhereIn(String text) {
        return parts(text).stream().flatMap(TechnologyNames::groups)
                .map(words -> nameOf(String.join("", words)))
                .collect(Collectors.toSet());
    }

    static boolean hasCapital(String word) {
        return word.chars().anyMatch(Character::isUpperCase);
    }

    private static boolean isEverydayWord(String word) {
        return word.length() == 1 || EVERYDAY_WORDS.contains(singular(Words.plain(word)));
    }

    // ----- names and kinds -------------------------------------------------

    /** @param label how the report writes it, or null when it is the name that the ad gives */
    record Tool(String label, String name) {
    }

    static boolean isKnown(String name) {
        return KNOWN.contains(name);
    }

    /** What shows this name in a CV: the name itself, or a tool of that kind. */
    static List<Tool> thatShow(String name) {
        return Stream.concat(Stream.of(new Tool(null, name)), toolsOf(name)).toList();
    }

    /** The same for a job: Django shows Python there. */
    static List<Tool> thatShowInAJob(String name) {
        Stream<Tool> frameworks = SHOWN_BY.entrySet().stream().filter(entry -> nameOf(entry.getKey()).equals(name))
                .flatMap(entry -> split(entry.getValue()).stream()).map(tool -> new Tool(tool, nameOf(tool)));
        return Stream.concat(thatShow(name).stream(), frameworks).toList();
    }

    /** What is worth something for years with this name: React for Angular, its language, or a close one. */
    static List<Tool> closeToInAJob(String name) {
        Stream<String> itsLanguages = SHOWN_BY.entrySet().stream()
                .filter(entry -> namesOf(split(entry.getValue())).contains(name)).map(Map.Entry::getKey);
        Stream<String> closeLanguages = CLOSE_LANGUAGES.stream().map(TechnologyNames::split)
                .filter(languages -> namesOf(languages).contains(name)).flatMap(List::stream);
        return Stream.concat(sameJobAs(name).stream(),
                Stream.concat(itsLanguages, closeLanguages).map(tool -> new Tool(tool, nameOf(tool)))).toList();
    }

    /** Whether it is a language or a framework. */
    static boolean isStack(String name) {
        return STACK.contains(name);
    }

    /** The same for a word as it is written: "JS", "Angular". */
    static boolean isStackWord(String word) {
        return isStack(nameOf(word));
    }

    /** The other tools that do the same job: Kafka for RabbitMQ. */
    static List<Tool> sameJobAs(String name) {
        return KINDS.stream()
                .filter(kind -> kind.sameJob() && namesOf(kind.tools()).contains(name))
                .flatMap(kind -> kind.tools().stream())
                .map(tool -> new Tool(tool, nameOf(tool)))
                .filter(tool -> !tool.name().equals(name))
                .toList();
    }

    /**
     * Whether one of the names is enough: "Python or Go", "monitoring (Datadog, Grafana)", "AWS/GCP",
     * "Java/Kotlin". "Docker/Kubernetes" and "Java (Spring, Hibernate)" ask for everything.
     */
    static boolean oneIsEnough(String inAd) {
        List<String> asked = askedIn(inAd);
        int bracket = inAd.indexOf('(');
        boolean examples = bracket >= 0
                && askedIn(inAd.substring(0, bracket)).stream().allMatch(TechnologyNames::isKind);
        boolean choice = inAd.contains("/")
                && (namesOf(split(LANGUAGES)).containsAll(asked) || KINDS.stream().anyMatch(kind -> kind.sameJob()
                && Stream.of(kind.names(), kind.tools()).flatMap(List::stream).map(TechnologyNames::nameOf)
                .collect(Collectors.toSet()).containsAll(asked)));
        return examples || choice || ONE_OF.matcher(Words.plain(inAd)).find();
    }

    /**
     * Whether a job with these names has all the languages and the frameworks that an ad asks for. One of them
     * is enough in "Java or Kotlin", and in "C/C++" or "React/Angular", which do the same job. Not in
     * "3 years or more of Java/Angular".
     */
    static boolean isTheWholeStack(String inAd, Collection<String> shown) {
        List<String> asked = stackIn(inAd);
        List<MatchResult> names = Words.places(inAd).stream()
                .filter(word -> hasCapital(word.group()) && isStack(nameOf(word.group()))
                        || CLEAR_IN_LOWER_CASE.contains(nameOf(word.group()))).toList();
        String fromFirstToLast = names.isEmpty() ? ""
                : inAd.substring(names.getFirst().start(), names.getLast().end());
        if (ONE_OF.matcher(Words.plain(fromFirstToLast)).find()) {
            return asked.stream().anyMatch(shown::contains);
        }
        return asked.stream().allMatch(name -> shown.contains(name)
                || fromFirstToLast.contains("/") && shown.stream().anyMatch(other -> doTheSameJob(name, other)));
    }

    private static boolean doTheSameJob(String name, String other) {
        return Stream.concat(Stream.of(split(LANGUAGES)), KINDS.stream().filter(Kind::sameJob).map(Kind::tools))
                .anyMatch(tools -> namesOf(tools).containsAll(Set.of(name, other)));
    }

    /** "Java or an equivalent", "languages such as Java": what the ad names isn't all that counts. */
    static boolean acceptsOthers(String inAd) {
        return OPEN_LIST.matcher(Words.plain(inAd)).find();
    }

    /** "Monitoring" is a kind. "Java" isn't, although Java EE shows it. */
    private static boolean isKind(String name) {
        return toolsOf(name).findAny().isPresent()
                && KINDS.stream().noneMatch(kind -> namesOf(kind.tools()).contains(name));
    }

    private static Stream<Tool> toolsOf(String name) {
        return KINDS.stream()
                .filter(kind -> nameOf(kind.names().getFirst()).equals(name))
                .flatMap(kind -> kind.tools().stream())
                .map(tool -> new Tool(tool, nameOf(tool)));
    }

    // ----- cutting and spelling --------------------------------------------

    /** The words of each part of a text, without the versions. "Spring Boot" is one word here. */
    private static List<List<String>> parts(String text) {
        String withJs = JS_ENDING.matcher(Words.withoutAccents(text)).replaceAll("js");
        String joined = NAMES_OF_SEVERAL_WORDS.matcher(withJs).replaceAll(TechnologyNames::asOneWord);
        return SEPARATOR.splitAsStream(joined)
                .map(part -> Words.cut(part).stream().filter(word -> !NUMBER.matcher(word).matches()).toList())
                .filter(part -> !part.isEmpty())
                .toList();
    }

    /** The groups are the words of the name, without a plural: "tests unitaires" becomes "testunitaire". */
    private static String asOneWord(MatchResult name) {
        return IntStream.rangeClosed(1, name.groupCount()).mapToObj(name::group)
                .filter(Objects::nonNull)
                .collect(Collectors.joining());
    }

    /** Each word, and each group of words that could be one name. */
    private static Stream<List<String>> groups(List<String> part) {
        return IntStream.range(0, part.size()).boxed()
                .flatMap(from -> IntStream.rangeClosed(from + 1, Math.min(part.size(), from + LONGEST_NAME))
                        .mapToObj(to -> part.subList(from, to)));
    }

    /** One way to write a name, the same for all its spellings. */
    private static String nameOf(String text) {
        String spelling = spelling(text);
        return SAME_NAME.getOrDefault(spelling, spelling);
    }

    private static Set<String> namesOf(Collection<String> texts) {
        return texts.stream().map(TechnologyNames::nameOf).collect(Collectors.toSet());
    }

    /** "Spring Boot" and "Springboot" are both "springboot", "React.js" is "react", "HTML5" is "html". */
    private static String spelling(String text) {
        String word = String.join("", Words.of(JS_ENDING.matcher(text).replaceAll("js")));
        word = VERSION_ENDING.matcher(word).replaceFirst("");
        // Angular and AngularJS are two frameworks. "js" alone is JavaScript.
        if (word.endsWith("js") && word.length() > 3 && !word.equals("angularjs")) {
            word = word.substring(0, word.length() - 2);
        }
        return singular(word);
    }

    private static String singular(String word) {
        return word.length() > 3 && word.endsWith("s") && !word.endsWith("ss")
                ? word.substring(0, word.length() - 1) : word;
    }

    // ----- reading the tables ----------------------------------------------

    private static Kind kind(String names, String tools) {
        return new Kind(split(names), split(tools), false);
    }

    private static Kind sameJob(String names, String tools) {
        return new Kind(split(names), split(tools), true);
    }

    private static List<String> split(String names) {
        return List.of(names.split(", "));
    }

    private static Stream<String> everyName() {
        return Stream.of(OTHER_NAMES.keySet().stream(), OTHER_NAMES.values().stream(), split(MORE_NAMES).stream(),
                        KINDS.stream().flatMap(kind -> kind.names().stream()),
                        KINDS.stream().flatMap(kind -> kind.tools().stream()))
                .flatMap(names -> names);
    }

    private static Map<String, String> sameNames() {
        Map<String, String> names = new HashMap<>();
        OTHER_NAMES.forEach((other, name) -> names.put(spelling(other), spelling(name)));
        KINDS.forEach(kind -> kind.names().forEach(name ->
                names.put(spelling(name), spelling(kind.names().getFirst()))));
        return Map.copyOf(names);
    }

    /** The longest names first: "Google Cloud Platform" before "Google Cloud". */
    private static Pattern namesOfSeveralWords() {
        String names = everyName()
                .map(name -> JS_ENDING.matcher(Words.withoutAccents(name)).replaceAll("js"))
                .filter(name -> Words.cut(name).size() > 1)
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(name -> Words.cut(name).stream().map(word -> "(" + Pattern.quote(word) + ")s?")
                        .collect(Collectors.joining(name.contains("/") ? "[\\s./-]*" : "[\\s.-]*")))
                .collect(Collectors.joining("|"));
        return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + names + ")(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE);
    }
}
