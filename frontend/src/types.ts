export type Role = 'ROLE_ATTENDEE' | 'ROLE_ORGANIZER' | 'ROLE_STAFF' | 'ROLE_ADMIN'
export type EventStatus = 'DRAFT' | 'PUBLISHED' | 'CANCELLED' | 'COMPLETED'
export type TicketStatus = 'PURCHASED' | 'CANCELLED' | 'PENDING_PAYMENT' | 'REFUND_PENDING' | 'EXPIRED'

export interface Page<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
  first: boolean
  last: boolean
}

export interface TicketType {
  id: string
  name: string
  price: number
  description?: string
  totalAvailable?: number | string
}

export interface EventSummary {
  id: string
  name: string
  start: string
  end: string
  venue: string
  salesStart?: string
  salesEnd?: string
  status?: EventStatus
  ticketTypes?: TicketType[]
}

export interface EventDetails extends EventSummary {
  ticketTypes: TicketType[]
  createdAt?: string
  updatedAt?: string
}

export interface EventPhoto {
  photoId: string
  eventId: string
  uploaderName: string
  fileName: string
  photoUrl: string
  uploadedAt: string
}

export interface TicketSummary {
  id: string
  status: TicketStatus
  ticketType: TicketType
}

export interface TicketDetails {
  id: string
  status: TicketStatus
  price: number
  description?: string
  eventName: string
  eventVenue: string
  eventStart: string
  eventEnd: string
}

export interface WaitingRoomStatus {
  eventId: string
  status: 'WAITING' | 'ADMITTED' | 'NOT_IN_QUEUE'
  position?: number
  totalWaiting?: number
  passRemainingSeconds?: number
  message: string
}

export interface Analytics {
  totalEvents: number
  publishedEvents: number
  draftEvents: number
  totalTicketsSold: number
  totalRevenueINR: number
  totalWaitlistCount: number
  totalTicketsValidated: number
}

export interface TokenProfile {
  sub: string
  name?: string
  preferred_username?: string
  email?: string
  realm_access?: { roles?: string[] }
  roles?: string[]
}
