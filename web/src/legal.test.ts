import { describe, expect, it } from "vitest";
import page from "../index.html?raw";
import notice from "../legal.html?raw";

function parse(html: string): Document {
  return new DOMParser().parseFromString(html, "text/html");
}

describe("the legal notice", () => {
  it("has a blank for the name and for the address, where the server writes them", () => {
    // LegalNotice.java looks for exactly these two. Without them, RoleLens doesn't start.
    expect(notice.match(/\{\{.*?\}\}/g)).toEqual(["{{name}}", "{{name}}", "{{email}}", "{{email}}"]);
    expect(parse(notice).querySelector('a[href="mailto:{{email}}"]')?.textContent).toBe("{{email}}");
  });

  it("needs no script: it can be read whatever happens", () => {
    expect(parse(notice).querySelector("script")).toBeNull();
  });
});

// Another site would learn the IP address of each visitor, and the notice says that nothing follows them.
it.each([
  ["the page", page],
  ["the legal notice", notice],
])("loads nothing from another site: %s", (_, html) => {
  const loaded = [...parse(html).querySelectorAll("link[href], [src]")].map(
    (element) => element.getAttribute("href") ?? element.getAttribute("src"),
  );

  expect(loaded.length).toBeGreaterThan(1);
  for (const address of loaded) expect(address).toMatch(/^\/[^/]/);
});
