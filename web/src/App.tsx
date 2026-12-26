import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { MAX_CV_SIZE_BYTES, uploadCv, type CvUploadResponse } from "./api/cvService";
import {
  createPosting,
  listPostings,
  MAX_AD_LENGTH,
  type PostingDetails,
  type PostingResponse,
} from "./api/postings";
import CvPanel from "./components/CvPanel";
import CvUploader from "./components/CvUploader";
import Example from "./components/Example";
import JobBox from "./components/JobBox";
import PostingPanel from "./components/PostingPanel";
import SavedAds from "./components/SavedAds";
import { AD_NOT_READ, AD_TOO_LONG, adErrorFor, CV_TOO_BIG, cvErrorFor } from "./messages";
import "./App.css";

/** The page has two sides: the job ad and the CV. */
type Side = "job" | "cv";

function App() {
  /** What is in the box. */
  const [text, setText] = useState("");
  /** The text that is being read right now. */
  const [readingText, setReadingText] = useState<string | null>(null);
  /** The last ad that was read. A refused text doesn't replace it. */
  const [ad, setAd] = useState<{ text: string; details: PostingDetails } | null>(null);
  const [adError, setAdError] = useState<string | null>(null);
  /** True when the user wants to read another ad: the box takes the place of the last one. */
  const [isBoxOpen, setIsBoxOpen] = useState(false);
  const [postings, setPostings] = useState<PostingResponse[] | null>(null);
  const [hasListFailed, setHasListFailed] = useState(false);
  /** Name of the CV that is being read, or that was read. */
  const [cvFileName, setCvFileName] = useState<string | null>(null);
  const [cv, setCv] = useState<CvUploadResponse | null>(null);
  const [isUploadingCv, setIsUploadingCv] = useState(false);
  const [cvError, setCvError] = useState<string | null>(null);

  /** The ad on screen: the one that is being read, or else the last one. null when the box is there. */
  const shownAd = readingText !== null ? { text: readingText, details: null } : isBoxOpen ? null : ad;
  const isCvShown = cv !== null && !isUploadingCv;
  // Home is where nothing has been read yet. As soon as there is a document, the page is for reading.
  const isHome = !shownAd && !ad && !cv;

  // Small screens show one side at a time: the one the user chose, or else the one with something to read.
  const [chosenSide, setChosenSide] = useState<Side | null>(null);
  const side = chosenSide ?? (cv && !shownAd ? "cv" : "job");

  // Each side comes back where it was left, to compare the two.
  const scrollOf = useRef({ job: 0, cv: 0 });
  useLayoutEffect(() => {
    window.scrollTo(0, scrollOf.current[side]);
  }, [side]);

  useEffect(() => {
    void loadPostings();
  }, []);

  async function loadPostings() {
    try {
      const data = await listPostings();
      setPostings(data);
      setHasListFailed(false);
    } catch {
      setHasListFailed(true);
    }
  }

  function handleRetryList() {
    // Take the error away first: if this try fails too, it comes back and the click is not a dead one.
    setHasListFailed(false);
    void loadPostings();
  }

  function handleSwitch(next: Side) {
    scrollOf.current[side] = window.scrollY;
    setChosenSide(next);
  }

  function handleReadAnother() {
    scrollOf.current.job = 0;
    setChosenSide("job");
    setIsBoxOpen(true);
  }

  async function handleRead() {
    const trimmed = text.trim();
    if (!trimmed) return;

    if (trimmed.length > MAX_AD_LENGTH) {
      setAdError(AD_TOO_LONG);
      return;
    }

    // The text becomes a document at once. The marks and the notes come when it has been read.
    setReadingText(trimmed);
    setAdError(null);
    window.scrollTo(0, 0);
    try {
      const details = await createPosting({ source: "PASTE", text: trimmed });
      if (details.posting) {
        setAd({ text: trimmed, details });
        setText("");
        setIsBoxOpen(false);
      } else {
        // Saved, but not read: the box comes back with the text, and one click tries again.
        setAdError(AD_NOT_READ);
      }
      void loadPostings();
    } catch (error) {
      setAdError(adErrorFor(error));
    } finally {
      setReadingText(null);
    }
  }

  async function handleCvSelected(file: File) {
    setCvError(null);

    if (file.size > MAX_CV_SIZE_BYTES) {
      // The file on screen is always the last one chosen: never the old CV beside an error about the new one.
      setCv(null);
      setCvFileName(null);
      setCvError(CV_TOO_BIG);
      return;
    }

    setCvFileName(file.name);
    setIsUploadingCv(true);
    try {
      setCv(await uploadCv(file));
    } catch (error) {
      setCv(null);
      setCvFileName(null);
      setCvError(cvErrorFor(error));
    } finally {
      setIsUploadingCv(false);
    }
  }

  const savedAds = <SavedAds postings={postings} hasFailed={hasListFailed} onRetry={handleRetryList} />;

  return (
    <div className={isHome ? "app is-home" : "app is-reading"}>
      <header className="top">
        <p className="brand">
          {/* In geometry, a lens is the part that two circles share: here, the job and the CV. */}
          <svg viewBox="1.5 5.5 29 21" aria-hidden="true">
            <path d="M16 7.94a9 9 0 0 1 0 16.12a9 9 0 0 1 0-16.12z" />
            <circle cx="12" cy="16" r="9" />
            <circle cx="20" cy="16" r="9" />
          </svg>
          RoleLens
        </p>
        {shownAd?.details && (
          <>
            <a href="#saved" onClick={() => setChosenSide("job")}>
              Saved job ads
            </a>
            <button type="button" className="btn" onClick={handleReadAnother}>
              Read another ad
            </button>
          </>
        )}
      </header>

      {!isHome && (
        <nav className="switch" aria-label="Show">
          <button type="button" aria-pressed={side === "job"} onClick={() => handleSwitch("job")}>
            Job ad
          </button>
          <button type="button" aria-pressed={side === "cv"} onClick={() => handleSwitch("cv")}>
            Your CV
          </button>
        </nav>
      )}

      <main className={`sides is-on-${side}`}>
        <h1 className={isHome ? "headline" : "visually-hidden"}>See exactly where you stand.</h1>

        {/* The key gives a new element for new content, so that it starts at its top. */}
        <div key={shownAd ? "document" : "box"} className={`side side-job${shownAd ? " has-margin" : ""}`}>
          {!shownAd && ad && (
            <button type="button" className="link" onClick={() => setIsBoxOpen(false)}>
              Back to {ad.details.title ?? "the last ad"}
            </button>
          )}
          {shownAd ? (
            <PostingPanel text={shownAd.text} details={shownAd.details} />
          ) : (
            <JobBox
              text={text}
              onChange={setText}
              onRead={handleRead}
              error={adError}
              autoFocus={isBoxOpen || adError !== null}
            />
          )}
          {!isHome && postings?.length !== 0 && savedAds}
        </div>

        <div className={`side side-cv${isCvShown ? " has-margin" : ""}`}>
          <CvUploader
            onFileSelected={handleCvSelected}
            isUploading={isUploadingCv}
            fileName={cvFileName}
            error={cvError}
            isNextStep={shownAd !== null && cv === null}
          >
            {isCvShown && <CvPanel key={cv.id} rawText={cv.rawText} profile={cv.profile} />}
            {isHome && (postings?.length === 0 || hasListFailed) && <Example />}
            {isHome && savedAds}
          </CvUploader>
        </div>
      </main>
    </div>
  );
}

export default App;
