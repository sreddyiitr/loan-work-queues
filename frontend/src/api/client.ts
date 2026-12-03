/** An error whose message can be shown to the user. */
export class ApiError extends Error {}

export interface Api {
  get<T>(path: string): Promise<T>;
  /** For every call that changes something, and for simulation and previews. */
  send<T = void>(method: 'POST' | 'PUT' | 'DELETE', path: string, body?: unknown): Promise<T>;
}

/** Paths are relative to the base path. The user is empty for read-only use. */
export function createApi(basePath: string, user: string): Api {
  async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
    const headers: Record<string, string> = {};
    if (user) {
      headers['X-User'] = user;
      headers['X-Role'] = 'SUPERVISOR';
    }
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
    }
    let response: Response;
    try {
      response = await fetch(basePath + path, { method, headers, body: JSON.stringify(body) });
    } catch {
      throw new ApiError('The server cannot be reached');
    }
    const text = await response.text();
    if (!response.ok) {
      throw new ApiError(detail(text) ?? `The request failed (${response.status})`);
    }
    return (text ? JSON.parse(text) : undefined) as T;
  }
  return {
    get: (path) => call('GET', path),
    send: call,
  };
}

/** The backend answers with problem details; a proxy in between may not. */
function detail(text: string): string | undefined {
  try {
    return JSON.parse(text).detail;
  } catch {
    return undefined;
  }
}
