import { useEffect, useState } from "react";
import { getCurrentCv, MAX_CV_SIZE_BYTES, uploadCv, type CvDetails } from "./api/cvService";
import { CV_TOO_BIG, cvErrorFor, LAST_CV_NOT_LOADED } from "./messages";

/** Why there is no new CV, and what to do about it. The name says which file was refused. */
export interface CvError {
  fileName?: string;
  text: string;
}

/** The CV that the job ads are compared with: the last one uploaded, kept from one visit to the next. */
export function useCv() {
  /** undefined until the API has answered, null when there is no CV yet. */
  const [cv, setCv] = useState<CvDetails | null | undefined>(undefined);
  /** The name of the file that is being read right now. */
  const [readingName, setReadingName] = useState<string | null>(null);
  const [hasLoadFailed, setHasLoadFailed] = useState(false);
  const [uploadError, setUploadError] = useState<CvError | null>(null);

  useEffect(() => {
    let isGone = false;
    getCurrentCv().then(
      (last) => {
        // A CV uploaded in the meantime is newer.
        if (!isGone) setCv((current) => current ?? last ?? null);
      },
      () => {
        if (isGone) return;
        setCv((current) => current ?? null);
        setHasLoadFailed(true);
      },
    );
    return () => {
      isGone = true;
    };
  }, []);

  /** Gives true when the file was read. A refused one doesn't replace the CV that is there. */
  async function upload(file: File): Promise<boolean> {
    const fileName = file.name;
    if (file.size > MAX_CV_SIZE_BYTES) {
      setUploadError({ fileName, text: CV_TOO_BIG });
      return false;
    }

    setUploadError(null);
    setReadingName(fileName);
    try {
      setCv(await uploadCv(file));
      return true;
    } catch (failure) {
      setUploadError({ fileName, text: cvErrorFor(failure) });
      return false;
    } finally {
      setReadingName(null);
    }
  }

  const isStillMissing = hasLoadFailed && !cv && !readingName;
  const error = uploadError ?? (isStillMissing ? { text: LAST_CV_NOT_LOADED } : null);
  return { cv, readingName, error, upload };
}
