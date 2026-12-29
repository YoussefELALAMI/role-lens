/**
 * Thin fetch wrapper. Nothing here knows about job postings or any other
 * domain concept — that lives in the per-resource modules (e.g. postings.ts).
 * Keeping this generic is what lets HTTP concerns stay out of the pages.
 */

const BASE_URL = "/api";

export class ApiError extends Error {
  readonly status: number;
  /** False when the answer had no message of our API, for example when it comes from a proxy in front of it. */
  readonly isFromApi: boolean;

  constructor(status: number, message: string, isFromApi = true) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.isFromApi = isFromApi;
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  // For FormData the browser must set Content-Type itself, because the value
  // includes the generated multipart boundary.
  const defaultHeaders: HeadersInit =
    init.body instanceof FormData ? {} : { "Content-Type": "application/json" };

  const response = await fetch(`${BASE_URL}${path}`, {
    ...init,
    headers: {
      ...defaultHeaders,
      ...init.headers,
    },
  });

  if (!response.ok) {
    const message = await readErrorMessage(response);
    throw message !== null
      ? new ApiError(response.status, message)
      : new ApiError(response.status, response.statusText || `Request failed with status ${response.status}`, false);
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return (await response.json()) as T;
}

/** What the API says about its refusal, or null when there is nothing from it in the answer. */
async function readErrorMessage(response: Response): Promise<string | null> {
  try {
    const body = await response.json();
    return body && typeof body.message === "string" ? body.message : null;
  } catch {
    // Response body wasn't JSON (or was empty).
    return null;
  }
}

export const httpClient = {
  get: <T>(path: string): Promise<T> => request<T>(path, { method: "GET" }),

  post: <T>(path: string, body?: unknown): Promise<T> =>
    request<T>(path, { method: "POST", body: JSON.stringify(body) }),

  postForm: <T>(path: string, form: FormData): Promise<T> =>
    request<T>(path, { method: "POST", body: form }),

  delete: (path: string): Promise<void> => request<void>(path, { method: "DELETE" }),
};
