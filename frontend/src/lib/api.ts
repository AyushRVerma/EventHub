import { config } from './config'

export class ApiError extends Error {
  constructor(message: string, public status: number, public payload?: unknown) {
    super(message)
  }
}

let tokenProvider: () => Promise<string | undefined> = async () => undefined

export const setTokenProvider = (provider: () => Promise<string | undefined>) => {
  tokenProvider = provider
}

export async function api<T>(path: string, options: RequestInit = {}): Promise<T> {
  const token = await tokenProvider()
  const headers = new Headers(options.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  const response = await fetch(`${config.apiUrl}${path}`, { ...options, headers })
  if (!response.ok) {
    const payload = await response.json().catch(() => undefined)
    const message = (payload as { error?: string } | undefined)?.error || `Request failed (${response.status})`
    throw new ApiError(message, response.status, payload)
  }
  if (response.status === 204) return undefined as T
  const type = response.headers.get('content-type') || ''
  return type.includes('application/json') ? response.json() : (response.text() as Promise<T>)
}

export async function apiBlob(path: string): Promise<Blob> {
  const token = await tokenProvider()
  const response = await fetch(`${config.apiUrl}${path}`, { headers: token ? { Authorization: `Bearer ${token}` } : {} })
  if (!response.ok) throw new ApiError(`Download failed (${response.status})`, response.status)
  return response.blob()
}

export const photoUrl = (path: string) => path.startsWith('http') ? path : `${config.apiUrl.replace(/\/api\/v1$/, '')}${path}`
