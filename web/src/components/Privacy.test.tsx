import { render } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import Privacy from "./Privacy";

afterEach(() => {
  vi.unstubAllEnvs();
});

const TO_MISTRAL =
  "To read them, it sends their text, contact details included, to Mistral AI, which keeps it for up to 30 days.";

it("says that the texts stay on the computer of the user, and who else reads them", () => {
  const { container } = render(<Privacy />);

  expect(container).toHaveTextContent(`RoleLens keeps your CV and your ads on this computer. ${TO_MISTRAL}`);
});

it("says online who can open the texts, when they are deleted, and who else reads them", () => {
  vi.stubEnv("VITE_ONLINE", "true");

  const { container } = render(<Privacy />);

  expect(container).toHaveTextContent(
    `No other visitor can open your CV or your ads. RoleLens deletes them after a day, and from its backup about a day later. ${TO_MISTRAL}`,
  );
});
