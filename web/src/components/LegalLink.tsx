import { isOnline } from "../online";

/**
 * Online, the legal notice must be one click away from every screen. It opens in a new tab: in this one, an ad that was
 * pasted but not read yet would be lost.
 */
export default function LegalLink() {
  if (!isOnline()) return null;

  return (
    <a className="link" href="/legal.html" target="_blank">
      Privacy and legal notice <span className="visually-hidden">(opens in a new tab)</span>
    </a>
  );
}
