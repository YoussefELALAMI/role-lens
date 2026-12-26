import type { ExtractedPosting } from "../api/postings";
import { markAd } from "../marks";
import MarkedText from "./MarkedText";
import NotStated from "./NotStated";

const TEXT = `At least three years in a web team.
Java and Spring Boot, used at work.
Fluent English, spoken every day.
Experience with Kubernetes is a plus.`;

const POSTING: ExtractedPosting = {
  title: null,
  company: null,
  language: "en",
  location: null,
  remote: null,
  mustHaves: [
    { id: "R1", type: "experience", text: "At least three years" },
    { id: "R2", type: "technology", text: "Java" },
    { id: "R3", type: "technology", text: "Spring Boot" },
    { id: "R4", type: "language", text: "Fluent English" },
  ],
  niceToHaves: [{ id: "N1", type: "technology", text: "Kubernetes" }],
  yearsRequired: 3,
  languagesRequired: ["English"],
};

const MARKED = markAd(TEXT, POSTING);

/** What a result looks like, before there is one. It goes through the same code as a real ad. */
export default function Example() {
  return (
    <section aria-labelledby="example-title">
      <h2 id="example-title" className="list-title">
        Example
      </h2>
      <div className="example">
        <MarkedText {...MARKED} language={POSTING.language} />
        <div className="row">
          <p>The ad says nothing about remote work.</p>
          <div className="notes">
            <NotStated facts={["remote work"]} />
          </div>
        </div>
      </div>
    </section>
  );
}
