export const money = (value?: number) =>
  new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 }).format(value ?? 0)

export const dateTime = (value?: string) => {
  if (!value) return 'To be announced'
  return new Intl.DateTimeFormat('en-IN', {
    weekday: 'short', day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit',
  }).format(new Date(value))
}

export const dateParts = (value: string) => {
  const date = new Date(value)
  return {
    month: new Intl.DateTimeFormat('en', { month: 'short' }).format(date).toUpperCase(),
    day: new Intl.DateTimeFormat('en', { day: '2-digit' }).format(date),
  }
}

export const initials = (name?: string) => (name || 'Event Hub').split(' ').map((word) => word[0]).join('').slice(0, 2).toUpperCase()
