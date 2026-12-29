import { isOnline } from "../online";
import LegalLink from "./LegalLink";

/** What happens to the texts that people give. When the API, the host or the provider of the model changes, this must follow. */
export default function Privacy() {
  return (
    <p>
      {isOnline()
        ? "No other visitor can open your CV or your ads. RoleLens deletes them after a day, and from its backup about a day later."
        : "RoleLens keeps your CV and your ads on this computer."}{" "}
      To read them, it sends their text, contact details included, to Mistral AI, which keeps it for up to 30 days.{" "}
      <LegalLink />
    </p>
  );
}
