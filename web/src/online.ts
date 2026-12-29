/**
 * True on the internet, false on your own computer. Online, everything is deleted after a day, and the page says so.
 * It is chosen when the page is built, by the Dockerfile at the root of the repository.
 */
export function isOnline(): boolean {
  return import.meta.env.VITE_ONLINE === "true";
}
