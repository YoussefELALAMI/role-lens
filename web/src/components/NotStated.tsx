/** What the ad doesn't say, each with a blank after it, as on a form that nobody filled in. */
export default function NotStated({ facts }: { facts: string[] }) {
  return (
    <div className="not-stated">
      <b>Not stated</b>
      <ul>
        {facts.map((fact) => (
          <li key={fact}>{fact}</li>
        ))}
      </ul>
    </div>
  );
}
