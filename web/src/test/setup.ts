import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach, vi } from "vitest";

// jsdom has no layout, so it can't scroll.
window.scrollTo = vi.fn();
Element.prototype.scrollIntoView = vi.fn();

// Testing Library only unmounts automatically when test globals are on.
afterEach(() => {
  cleanup();
});
