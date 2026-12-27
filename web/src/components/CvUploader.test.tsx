import { cleanup, createEvent, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ComponentProps } from "react";
import { describe, expect, it, vi } from "vitest";
import CvUploader from "./CvUploader";

const pdf = new File(["%PDF-1.4"], "jane-cv.pdf", { type: "application/pdf" });
/** What the browser tells the page while a file is dragged, before it is dropped. */
const fileDrag = { dataTransfer: { types: ["Files"] } };

type Options = Partial<ComponentProps<typeof CvUploader>>;

function setup(options: Options = {}) {
  const onFileSelected = vi.fn();
  const { container } = render(
    <CvUploader
      onFileSelected={onFileSelected}
      isUploading={false}
      fileName={null}
      error={null}
      isNextStep={false}
      {...options}
    >
      <p>What was read from the CV</p>
    </CvUploader>,
  );
  const input = container.querySelector<HTMLInputElement>('input[type="file"]')!;
  const zone = container.firstElementChild as HTMLElement;
  return { onFileSelected, input, zone };
}

describe("CvUploader wording", () => {
  it("invites the user to drop a CV before there is one", () => {
    setup();

    expect(screen.getByText("Drop a PDF here, up to 5 MB.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Upload CV" })).toBeEnabled();
  });

  it("shows the file name and offers a replacement once a CV was read", () => {
    setup({ fileName: "jane-cv.pdf" });

    expect(screen.getByText("jane-cv.pdf")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Replace CV" })).toBeEnabled();
  });

  it("says it is reading the CV and disables the button while uploading", () => {
    setup({ isUploading: true, fileName: "jane-cv.pdf" });

    expect(screen.getByRole("button", { name: "Reading your CV…" })).toBeDisabled();
    expect(screen.getByRole("status")).toHaveTextContent("jane-cv.pdf");
    expect(screen.getByRole("status")).toHaveTextContent("Reading its text, then its skills.");
  });

  it("says why the last file was refused, in the place of the invitation", () => {
    setup({ error: { fileName: "photo.pdf", text: "This file is not a PDF." } });

    expect(screen.getByRole("alert")).toHaveTextContent("photo.pdf This file is not a PDF.");
    expect(screen.queryByText("Drop a PDF here, up to 5 MB.")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Upload CV" })).toBeEnabled();
  });

  it("keeps the name of the CV that is there beside the one that was refused", () => {
    setup({ fileName: "jane-cv.pdf", error: { fileName: "photo.pdf", text: "This file is not a PDF." } });

    expect(screen.getByRole("status")).toHaveTextContent("jane-cv.pdf");
    expect(screen.getByRole("alert")).toHaveTextContent("photo.pdf This file is not a PDF.");
    expect(screen.getByRole("button", { name: "Replace CV" })).toBeEnabled();
  });

  it("says that it is looking for the last CV, instead of asking for one", () => {
    setup({ isLoading: true });

    expect(screen.getByRole("status")).toHaveTextContent("Looking for the CV you uploaded last…");
    expect(screen.queryByText("Drop a PDF here, up to 5 MB.")).not.toBeInTheDocument();
  });

  it("offers to see the CV of the last visit, but not while another one is being read", async () => {
    const onOpen = vi.fn();
    setup({ fileName: "jane-cv.pdf", about: "52 skills found", onOpen });
    expect(screen.getByRole("status")).toHaveTextContent("52 skills found");

    await userEvent.click(screen.getByRole("button", { name: "See it" }));
    expect(onOpen).toHaveBeenCalledTimes(1);

    cleanup();
    setup({ fileName: "new-cv.pdf", about: "52 skills found", isUploading: true, onOpen });
    expect(screen.queryByRole("button", { name: "See it" })).not.toBeInTheDocument();
    expect(screen.queryByText("52 skills found")).not.toBeInTheDocument();
  });

  it("asks for the same CV again when an earlier version read it", () => {
    setup({ fileName: "jane-cv.pdf", about: "An earlier version read this CV.", isOutdated: true });

    expect(screen.getByRole("status")).toHaveTextContent("An earlier version read this CV.");
    expect(screen.getByRole("button", { name: "Upload it again" })).toBeEnabled();
  });
});

describe("CvUploader file picker", () => {
  it("only offers PDF files", () => {
    const { input } = setup();

    expect(input.accept).toContain("application/pdf");
    expect(input.accept).toContain(".pdf");
  });

  it("opens the file picker when the button is clicked", async () => {
    const { input } = setup();
    const openPicker = vi.spyOn(input, "click");

    await userEvent.click(screen.getByRole("button", { name: "Upload CV" }));

    expect(openPicker).toHaveBeenCalledTimes(1);
  });

  it("passes the chosen file on", async () => {
    const { input, onFileSelected } = setup();

    await userEvent.upload(input, pdf);

    expect(onFileSelected).toHaveBeenCalledTimes(1);
    expect(onFileSelected).toHaveBeenCalledWith(pdf);
  });

  it("fires again when the same file is chosen twice in a row", async () => {
    const { input, onFileSelected } = setup();

    await userEvent.upload(input, pdf);
    await userEvent.upload(input, pdf);

    expect(onFileSelected).toHaveBeenCalledTimes(2);
  });

  it("does nothing when the picker is closed without a file", () => {
    const { input, onFileSelected } = setup();

    fireEvent.change(input, { target: { files: [] } });

    expect(onFileSelected).not.toHaveBeenCalled();
  });
});

describe("CvUploader drag and drop", () => {
  it("passes a dropped file on", () => {
    const { zone, onFileSelected } = setup();

    fireEvent.drop(zone, { dataTransfer: { files: [pdf] } });

    expect(onFileSelected).toHaveBeenCalledWith(pdf);
  });

  it("takes a file dropped on what was read from the last CV", () => {
    const { onFileSelected } = setup({ fileName: "old-cv.pdf" });

    fireEvent.drop(screen.getByText("What was read from the CV"), { dataTransfer: { files: [pdf] } });

    expect(onFileSelected).toHaveBeenCalledWith(pdf);
  });

  it("ignores a drop that carries no file", () => {
    const { zone, onFileSelected } = setup();

    fireEvent.drop(zone, { dataTransfer: { files: [] } });

    expect(onFileSelected).not.toHaveBeenCalled();
  });

  it("neither takes a file nor invites one while a CV is still being read", () => {
    const { zone, onFileSelected } = setup({ isUploading: true });

    fireEvent.dragOver(zone, fileDrag);
    expect(zone).not.toHaveClass("is-dragging");

    fireEvent.drop(zone, { dataTransfer: { files: [pdf] } });
    expect(onFileSelected).not.toHaveBeenCalled();
  });

  it("highlights the area and says what a drop will do while a file is dragged over it", () => {
    const { zone } = setup();

    fireEvent.dragOver(zone, fileDrag);
    expect(zone).toHaveClass("is-dragging");
    expect(screen.getByText("Drop it to read it.")).toBeInTheDocument();

    fireEvent.dragLeave(zone);
    expect(zone).not.toHaveClass("is-dragging");
    expect(screen.getByText("Drop a PDF here, up to 5 MB.")).toBeInTheDocument();
  });

  it("says that a drop will replace the CV that is there", () => {
    const { zone } = setup({ fileName: "old-cv.pdf" });

    fireEvent.dragOver(zone, fileDrag);

    expect(screen.getByText("Drop it to replace this CV.")).toBeInTheDocument();
  });

  it("does not invite a drop when it is only text that is dragged", () => {
    const { zone } = setup({ fileName: "jane-cv.pdf" });

    fireEvent.dragOver(zone, { dataTransfer: { types: ["text/plain"] } });

    expect(zone).not.toHaveClass("is-dragging");
  });

  it("stays highlighted when the drag only moves over a child element", () => {
    const { zone } = setup();
    const child = screen.getByRole("button", { name: "Upload CV" });

    fireEvent.dragOver(zone, fileDrag);
    // jsdom's drag events have no relatedTarget, so set it by hand.
    const leave = createEvent.dragLeave(zone);
    Object.defineProperty(leave, "relatedTarget", { value: child });
    fireEvent(zone, leave);

    expect(zone).toHaveClass("is-dragging");
  });

  it("removes the highlight after a drop", () => {
    const { zone } = setup();

    fireEvent.dragOver(zone, fileDrag);
    fireEvent.drop(zone, { dataTransfer: { files: [pdf] } });

    expect(zone).not.toHaveClass("is-dragging");
  });

  it("stops the browser from opening a file dropped beside the area", () => {
    const { onFileSelected } = setup();

    // fireEvent returns false when the default action was prevented.
    expect(fireEvent.dragOver(document.body, fileDrag)).toBe(false);
    expect(fireEvent.drop(document.body, { dataTransfer: { types: ["Files"], files: [pdf] } })).toBe(false);
    expect(onFileSelected).not.toHaveBeenCalled();
  });

  it("leaves dragged text alone, so that it can still be dropped in the job ad box", () => {
    setup();

    expect(fireEvent.drop(document.body, { dataTransfer: { types: ["text/plain"] } })).toBe(true);
  });
});
