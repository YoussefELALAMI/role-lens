import type { CvProfile } from "../api/cvService";

interface SkillsPanelProps {
  /** null when the model gave no profile (no key, timeout, invalid answer). */
  profile: CvProfile | null;
}

export default function SkillsPanel({ profile }: SkillsPanelProps) {
  return (
    <section className="skills" aria-labelledby="skills-title">
      <header className="skills-head">
        <h2 id="skills-title">Skills found in your CV</h2>
        <p className="skills-sub">Each skill comes with the line of your CV that shows it.</p>
      </header>

      {profile === null ? (
        <p className="empty">The skills could not be read this time. Upload the CV again to retry.</p>
      ) : profile.skills.length === 0 ? (
        <p className="empty">No skill with a line of your CV to back it.</p>
      ) : (
        <ul className="skills-list">
          {profile.skills.map((skill, index) => (
            <li key={`${skill.name}-${index}`}>
              <span className="skill-name">{skill.name}</span>
              <q className="skill-quote">{skill.quote}</q>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
