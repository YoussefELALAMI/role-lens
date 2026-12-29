import { useEffect, useLayoutEffect, useRef, useState } from "react";
import {
  createPosting,
  deletePosting,
  getPosting,
  listPostings,
  MAX_AD_LENGTH,
  type PostingDetails,
  type PostingResponse,
} from "./api/postings";
import CvPanel from "./components/CvPanel";
import CvUploader from "./components/CvUploader";
import Example from "./components/Example";
import JobBox from "./components/JobBox";
import LegalLink from "./components/LegalLink";
import MatchPanel from "./components/MatchPanel";
import PostingPanel from "./components/PostingPanel";
import SavedAds from "./components/SavedAds";
import Switch from "./components/Switch";
import { skillsLabel } from "./labels";
import { AD_NOT_READ, AD_TOO_LONG, adErrorFor, CV_OUTDATED } from "./messages";
import { useCv } from "./useCv";
import { useMatch } from "./useMatch";
import "./App.css";

/** What the page can show: on the left the match report or the job ad, on the right the CV. */
type View = "report" | "job" | "cv";

const REPORT = ["report", "Report"] as const;
const JOB = ["job", "Job ad"] as const;
const CV = ["cv", "Your CV"] as const;

function App() {
  /** What is in the box. */
  const [text, setText] = useState("");
  /** The text that is being read right now. */
  const [readingText, setReadingText] = useState<string | null>(null);
  /** The last ad that was read or opened. A refused text doesn't replace it. */
  const [ad, setAd] = useState<PostingDetails | null>(null);
  const [adError, setAdError] = useState<string | null>(null);
  /** True when the user wants to read another ad: the box takes the place of the last one. */
  const [isBoxOpen, setIsBoxOpen] = useState(false);
  const [postings, setPostings] = useState<PostingResponse[] | null>(null);
  const [hasListFailed, setHasListFailed] = useState(false);

  const { cv, readingName, error: cvError, upload } = useCv();
  /** Home only names the CV of the last visit. Its text opens with the first ad, or when the user asks for it. */
  const [isCvOpen, setIsCvOpen] = useState(false);
  /** The line of the CV that was chosen in the report. A new object brings it on screen again. */
  const [proof, setProof] = useState<{ quote: string } | null>(null);

  // A CV that an earlier version read lacks skills: the report would call them missing.
  const { match, error: matchError, retry } = useMatch(ad, cv && !cv.outdated ? cv : null);

  /** The ad on screen: the one that is being read, or else the last one. null when the box is there. */
  const shownAd =
    readingText !== null ? { text: readingText, details: null } : ad && !isBoxOpen ? { text: ad.text, details: ad } : null;
  // Home is where nothing is open yet. As soon as there is a document, the page is for reading.
  const isHome = !shownAd && !ad && !(cv && isCvOpen);
  const isCvShown = Boolean(cv && !isHome && !readingName);

  /** The view that the user chose, or null for the one with the most to say. */
  const [chosenView, setChosenView] = useState<View | null>(null);
  const hasReport = Boolean(shownAd?.details && cv && !cv.outdated);
  const bestView: View = hasReport ? "report" : isCvShown && !shownAd ? "cv" : "job";
  /** Small screens show one view at a time. */
  const view = chosenView === null || (chosenView === "report" && !hasReport) ? bestView : chosenView;
  /** Wide screens always have the CV on the right, and one of these on the left. */
  const leftView = view !== "cv" ? view : hasReport ? "report" : "job";

  /** Each ad put on screen has its own number. The box is 0. */
  const [adNumber, setAdNumber] = useState(0);
  const leftPlace = `${shownAd ? adNumber : 0} ${leftView}`;
  const place = view === "cv" ? "cv" : leftPlace;

  // Each view comes back where it was left, to compare them. Something new starts at its top.
  // On a small screen it is the page that scrolls, on a wide one the left side.
  const leftRef = useRef<HTMLDivElement>(null);
  const pageScroll = useRef<Record<string, number>>({});
  const leftScroll = useRef<Record<string, number>>({});
  useLayoutEffect(() => {
    window.scrollTo(0, pageScroll.current[place] ?? 0);
    if (leftRef.current) leftRef.current.scrollTop = leftScroll.current[leftPlace] ?? 0;
  }, [place, leftPlace]);

  function keepScroll() {
    pageScroll.current[place] = window.scrollY;
    leftScroll.current[leftPlace] = leftRef.current?.scrollTop ?? 0;
  }

  /** Counts the ads that the user asked for: a late answer doesn't replace a newer one. */
  const lastRequest = useRef(0);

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

  function show(next: View) {
    keepScroll();
    setChosenView(next);
  }

  function handleReadAnother() {
    show("job");
    setIsBoxOpen(true);
  }

  function handleBackToLast() {
    keepScroll();
    setChosenView(null);
    setIsBoxOpen(false);
  }

  function handleShowQuote(quote: string) {
    setProof({ quote });
    show("cv");
  }

  /** Makes room for another ad: nothing about the last one stays on screen. */
  function startAd() {
    setAdNumber((last) => last + 1);
    setAdError(null);
    setChosenView(null);
    setProof(null);
    setIsCvOpen(true);
  }

  function showAd(saved: PostingDetails) {
    setAd(saved);
    setReadingText(null);
    setIsBoxOpen(false);
  }

  /** Gives true when the ad was read. If not, its text is in the box, to try again. */
  async function read(adText: string): Promise<boolean> {
    const request = ++lastRequest.current;
    // The text becomes a document at once. The marks and the notes come when it has been read.
    startAd();
    setReadingText(adText);

    let saved: PostingDetails | null = null;
    let error = AD_NOT_READ;
    try {
      saved = await createPosting({ source: "PASTE", text: adText });
      void loadPostings();
    } catch (failure) {
      error = adErrorFor(failure);
    }
    if (request !== lastRequest.current) return false;

    if (saved?.posting) {
      showAd(saved);
      return true;
    }
    setText(adText);
    setAdError(error);
    setReadingText(null);
    setIsBoxOpen(true);
    // On a small screen the CV would take the place of the ad, and hide why it was refused.
    setChosenView("job");
    return false;
  }

  async function handleRead() {
    const trimmed = text.trim();
    if (!trimmed) return;

    if (trimmed.length > MAX_AD_LENGTH) {
      setAdError(AD_TOO_LONG);
      return;
    }
    if (await read(trimmed)) setText("");
  }

  async function handleOpen(id: string) {
    const request = ++lastRequest.current;
    const saved = await getPosting(id);
    if (request !== lastRequest.current) return;

    if (saved.posting) {
      startAd();
      showAd(saved);
    } else {
      // The model could not read it when it was saved.
      await read(saved.text);
    }
  }

  async function handleDelete(id: string) {
    await deletePosting(id);
    setPostings((saved) => saved?.filter((posting) => posting.id !== id) ?? null);
    setAd((last) => (last?.id === id ? null : last));
    // The box takes its place. The list is on this side too, so stay here.
    if (ad?.id === id) setChosenView("job");
  }

  async function handleCvSelected(file: File) {
    setProof(null);
    if (await upload(file)) {
      setIsCvOpen(true);
      // On a small screen, someone who waits beside the CV goes on to the report.
      setChosenView((last) => (last === "cv" ? null : last));
    }
  }

  const savedAds = (
    <SavedAds
      postings={postings}
      hasFailed={hasListFailed}
      onRetry={handleRetryList}
      openId={shownAd?.details?.id ?? null}
      onOpen={handleOpen}
      onDelete={handleDelete}
    />
  );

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
            <a href="#saved" onClick={() => view === "cv" && show(leftView)}>
              Saved job ads
            </a>
            <button type="button" className="btn" onClick={handleReadAnother}>
              Read another ad
            </button>
          </>
        )}
      </header>

      {!isHome && (
        <Switch label="Show" views={hasReport ? [REPORT, JOB, CV] : [JOB, CV]} shown={view} onShow={show} />
      )}

      <main className={`sides is-on-${view === "cv" ? "cv" : "job"}`}>
        <h1 className={isHome ? "headline" : "visually-hidden"}>See exactly where you stand.</h1>

        <div ref={leftRef} className={`side side-job${shownAd ? " has-margin" : ""}`}>
          {shownAd ? (
            <PostingPanel
              key={adNumber}
              text={shownAd.text}
              details={shownAd.details}
              choice={
                hasReport && (
                  <Switch label="This ad" className="is-beside-cv" views={[REPORT, JOB]} shown={leftView} onShow={show} />
                )
              }
              report={
                leftView === "report" && (
                  <MatchPanel
                    match={match}
                    error={matchError}
                    onRetry={retry}
                    isReadingCv={readingName !== null}
                    language={shownAd.details?.posting?.language ?? null}
                    onShowQuote={handleShowQuote}
                  />
                )
              }
            />
          ) : (
            <>
              {ad && (
                <button type="button" className="link" onClick={handleBackToLast}>
                  Back to {ad.title ?? "the last ad"}
                </button>
              )}
              <JobBox
                text={text}
                onChange={setText}
                onRead={handleRead}
                error={adError}
                autoFocus={isBoxOpen || adError !== null}
              />
            </>
          )}
          {!isHome && postings?.length !== 0 && savedAds}
          {!isHome && <LegalLink />}
        </div>

        <div className={`side side-cv${isCvShown ? " has-margin" : ""}`}>
          <CvUploader
            onFileSelected={handleCvSelected}
            isUploading={readingName !== null}
            fileName={readingName ?? cv?.fileName ?? null}
            about={cv?.outdated ? CV_OUTDATED : cv && isHome ? skillsLabel(cv.profile) : undefined}
            isOutdated={cv?.outdated}
            isLoading={cv === undefined}
            error={cvError}
            isNextStep={shownAd !== null && (cv === null || cv?.outdated === true)}
            onOpen={cv && isHome ? () => setIsCvOpen(true) : undefined}
          >
            {cv && isCvShown && <CvPanel key={cv.id} rawText={cv.rawText} profile={cv.profile} proof={proof} />}
            {isHome && (postings?.length === 0 || hasListFailed) && <Example />}
            {isHome && savedAds}
          </CvUploader>
          {/* Without a CV on screen, the link is in the sentence about the texts */}
          {isCvShown && <LegalLink />}
        </div>
      </main>
    </div>
  );
}

export default App;
