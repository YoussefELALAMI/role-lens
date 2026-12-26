import { useEffect, type RefObject } from "react";

/**
 * Moves the focus to a result that has just appeared, for keyboards and screen readers: the button
 * that asked for it is gone or was disabled. Someone who is typing elsewhere is left alone.
 */
export function useFocusWhenFree(ref: RefObject<HTMLElement | null>) {
  useEffect(() => {
    if (document.activeElement === document.body) ref.current?.focus({ preventScroll: true });
  }, [ref]);
}
