interface SwitchProps<View extends string> {
  /** What the buttons are for, for screen readers. */
  label: string;
  className?: string;
  /** Each view with the name on its button. */
  views: readonly (readonly [View, string])[];
  shown: View;
  onShow: (view: View) => void;
}

/** Buttons that choose what is on screen. The pressed one says what is there now. */
export default function Switch<View extends string>({ label, className, views, shown, onShow }: SwitchProps<View>) {
  return (
    <nav className={`switch${className ? ` ${className}` : ""}`} aria-label={label}>
      {views.map(([view, name]) => (
        <button key={view} type="button" aria-pressed={view === shown} onClick={() => onShow(view)}>
          {name}
        </button>
      ))}
    </nav>
  );
}
