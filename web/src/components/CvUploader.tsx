import { useEffect, useRef, useState, type ChangeEvent, type DragEvent, type ReactNode } from "react";
import type { CvError } from "../useCv";
import Privacy from "./Privacy";

interface CvUploaderProps {
  onFileSelected: (file: File) => void;
  isUploading: boolean;
  /** Name of the CV that is being read, or that was read. */
  fileName: string | null;
  /** What to know about this CV. */
  about?: string;
  /** True when this CV has to be uploaded again to be read well. */
  isOutdated?: boolean;
  /** True until it is known whether there is a CV from an earlier visit. */
  isLoading?: boolean;
  /** Why the last file was refused. The CV that was there before stays. */
  error: CvError | null;
  /** True when a CV is the next thing to give: its button is then the main one. */
  isNextStep: boolean;
  /** Shows what was read from the CV. Left out when it is on screen already. */
  onOpen?: () => void;
  /** What is under the CV on its side of the page. A new PDF can be dropped anywhere on it. */
  children?: ReactNode;
}

export default function CvUploader({
  onFileSelected,
  isUploading,
  fileName,
  about,
  isOutdated = false,
  isLoading = false,
  error,
  isNextStep,
  onOpen,
  children,
}: CvUploaderProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [isDragging, setIsDragging] = useState(false);

  useEffect(() => {
    // A file dropped beside the CV would make the browser open it, and leave the app.
    function refuseFile(event: globalThis.DragEvent) {
      const dragged = event.dataTransfer;
      if (event.defaultPrevented || !dragged?.types.includes("Files")) return;
      event.preventDefault();
      dragged.dropEffect = "none";
    }

    window.addEventListener("dragover", refuseFile);
    window.addEventListener("drop", refuseFile);
    return () => {
      window.removeEventListener("dragover", refuseFile);
      window.removeEventListener("drop", refuseFile);
    };
  }, []);

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    // Clear the input so that picking the same file again still fires a change.
    event.target.value = "";
    if (file) onFileSelected(file);
  }

  function handleDragOver(event: DragEvent<HTMLDivElement>) {
    // Selected text can be dragged too.
    if (!event.dataTransfer.types.includes("Files")) return;
    event.preventDefault();
    if (!isUploading) setIsDragging(true);
  }

  function handleDragLeave(event: DragEvent<HTMLDivElement>) {
    // Moving over a child element also fires dragleave; ignore that.
    if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
      setIsDragging(false);
    }
  }

  function handleDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setIsDragging(false);
    const file = event.dataTransfer.files?.[0];
    if (file && !isUploading) onFileSelected(file);
  }

  return (
    <div
      className={`drop${isDragging ? " is-dragging" : ""}`}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
    >
      <section aria-labelledby="cv-title">
        <h2 id="cv-title" className="step">
          Your CV
        </h2>
        <div className={`source${isUploading ? " is-working" : ""}`}>
          <svg className="icon" viewBox="0 0 20 20" aria-hidden="true">
            {fileName ? <path d="M11.5 2.5h-6v15h9v-12zv3h3" /> : <path d="M10 13V3.5M6.5 7 10 3.5 13.5 7M3.5 13v3.5h13V13" />}
          </svg>
          <div>
            {isDragging ? (
              <p>{fileName ? "Drop it to replace this CV." : "Drop it to read it."}</p>
            ) : (
              <>
                <div role="status">
                  {fileName ? (
                    <p className="file-name">{fileName}</p>
                  ) : isLoading ? (
                    <p className="is-late">Looking for the CV you uploaded last…</p>
                  ) : (
                    !error && (
                      <>
                        <p>Drop a PDF here, up to 5 MB.</p>
                        <p className="promise">You'll see the skills it shows, the text an ATS gets, and how it matches each job ad.</p>
                      </>
                    )
                  )}
                  {isUploading ? (
                    <p>Reading its text, then its skills. This usually takes a few seconds.</p>
                  ) : (
                    fileName && about && <p>{about}</p>
                  )}
                </div>
                {error && (
                  <p className="error" role="alert">
                    {error.fileName && <b className="file-name">{error.fileName} </b>}
                    {error.text}
                  </p>
                )}
              </>
            )}
          </div>
          {onOpen && !isUploading && (
            <button type="button" className="btn" onClick={onOpen}>
              See it
            </button>
          )}
          <input ref={inputRef} type="file" accept="application/pdf,.pdf" onChange={handleChange} hidden />
          <button
            type="button"
            className={`btn${isNextStep ? " btn-main" : ""}`}
            onClick={() => inputRef.current?.click()}
            disabled={isUploading}
          >
            {isUploading ? "Reading your CV…" : isOutdated ? "Upload it again" : fileName ? "Replace CV" : "Upload CV"}
          </button>
        </div>
        <Privacy />
      </section>
      {children}
    </div>
  );
}
