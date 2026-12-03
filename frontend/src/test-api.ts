import { vi } from 'vitest';

export interface SentRequest {
  method: string;
  path: string;
  headers: Record<string, string>;
  body?: unknown;
}

type Answer = unknown | ((request: SentRequest) => unknown);

/** A problem response like the backend's. */
export class Problem {
  constructor(readonly status: number, readonly detail: string) {}
}

/**
 * Replaces fetch. Keys look like "GET /queues", values are the answer or a function returning it. Change the
 * returned answers to change later responses. Unknown requests get 404.
 */
export function fakeApi(answers: Record<string, Answer>) {
  const requests: SentRequest[] = [];
  vi.stubGlobal('fetch', async (url: string, init: RequestInit) => {
    const request: SentRequest = {
      method: init.method!,
      path: url.replace('/api/v1', ''),
      headers: init.headers as Record<string, string>,
      body: init.body ? JSON.parse(init.body as string) : undefined,
    };
    requests.push(request);
    const key = `${request.method} ${request.path}`;
    const answer = key in answers ? answers[key] : new Problem(404, `No fake for ${key}`);
    const result = await (typeof answer === 'function' ? answer(request) : answer);
    if (result instanceof Problem) {
      return new Response(JSON.stringify({ detail: result.detail }), { status: result.status });
    }
    return result === undefined ? new Response(null, { status: 204 }) : new Response(JSON.stringify(result));
  });
  return { requests, answers };
}
