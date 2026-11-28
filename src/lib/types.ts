// Shared types between the browser and the server API routes.

export type Role = "user" | "model";

export interface FunctionCall {
  name: string;
  args?: Record<string, unknown>;
}

export interface Part {
  text?: string;
  thought?: boolean;
  functionCall?: FunctionCall;
  functionResponse?: { name: string; response: Record<string, unknown> };
  inlineData?: { mimeType: string; data: string };
  thoughtSignature?: string;
}

export interface Content {
  role: Role;
  parts: Part[];
}

/** Context the browser sends with each request. Treated as data, never as instructions. */
export interface ClientContext {
  page: string;
  accent: string;
  time: string;
  language: string;
  memories: string[];
  conversationMode: string;
  screenShareActive: boolean;
}

export interface ChatRequest {
  model?: string;
  mode?: "chat" | "vision";
  contents: Content[];
  context?: Partial<ClientContext>;
}

/** NDJSON events streamed from /api/chat to the browser. */
export type StreamEvent =
  | { type: "text"; text: string }
  | { type: "call"; part: Part }
  | { type: "done"; finishReason?: string; usage?: { prompt?: number; output?: number; total?: number }; model: string }
  | { type: "error"; code: ErrorCode; message: string };

export type ErrorCode =
  | "no_key"
  | "bad_request"
  | "rate_limited"
  | "auth"
  | "quota"
  | "model"
  | "blocked"
  | "upstream"
  | "network"
  | "forbidden";

export const ALLOWED_MODELS = [
  "gemini-2.5-flash",
  "gemini-2.5-flash-lite",
  "gemini-2.5-pro",
  "gemini-2.0-flash",
] as const;

export type AllowedModel = (typeof ALLOWED_MODELS)[number];
