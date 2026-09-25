import { ArrowRight, CheckCircle2 } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { useAuth } from '../auth/AuthProvider'
import { api } from '../lib/api'
import type { Role } from '../types'

interface FormValues { name: string, email: string, password: string, role: Role }
export function RegisterPage() {
  const auth = useAuth()
  const [done, setDone] = useState(false)
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<FormValues>({ defaultValues: { role: 'ROLE_ATTENDEE' } })
  const submit = async (values: FormValues) => {
    try { await api('/auth/register', { method: 'POST', body: JSON.stringify(values) }); setDone(true) }
    catch (e) { toast.error(e instanceof Error ? e.message : 'Registration failed') }
  }
  return <div className="auth-page"><div className="auth-promise"><span className="eyebrow">Welcome to EventHub</span><h1>More moments.<br /><em>Less admin.</em></h1><p>Everything you need to discover, host, and enjoy events—beautifully organized in one place.</p><ul><li><CheckCircle2 /> One home for every ticket</li><li><CheckCircle2 /> Host and manage events with ease</li><li><CheckCircle2 /> Safe payments and QR entry</li></ul></div><div className="auth-card">{done ? <div className="success-panel"><CheckCircle2 /><span className="eyebrow">Account created</span><h2>You're ready to begin.</h2><p>Sign in with the email and password you just created.</p><button className="button primary large wide" onClick={() => auth.login(window.location.origin)}>Continue to sign in <ArrowRight size={18} /></button></div> : <><span className="eyebrow">Create account</span><h2>Tell us about yourself</h2><p>Choose how you plan to use EventHub. You can ask an admin to change your role later.</p><form onSubmit={handleSubmit(submit)} className="form-stack"><label>Full name<input {...register('name', { required: 'Name is required' })} placeholder="Your name" />{errors.name && <small className="field-error">{errors.name.message}</small>}</label><label>Email address<input {...register('email', { required: 'Email is required', pattern: { value: /^\S+@\S+\.\S+$/, message: 'Enter a valid email' } })} type="email" placeholder="you@example.com" />{errors.email && <small className="field-error">{errors.email.message}</small>}</label><label>Password<input {...register('password', { required: 'Password is required', minLength: { value: 6, message: 'Use at least 6 characters' } })} type="password" placeholder="At least 6 characters" />{errors.password && <small className="field-error">{errors.password.message}</small>}</label><fieldset><legend>I want to</legend><div className="choice-grid"><label><input type="radio" value="ROLE_ATTENDEE" {...register('role')} /><span><b>Attend events</b><small>Discover and buy tickets</small></span></label><label><input type="radio" value="ROLE_ORGANIZER" {...register('role')} /><span><b>Host events</b><small>Create and manage events</small></span></label></div></fieldset><button className="button primary large wide" disabled={isSubmitting}>{isSubmitting ? 'Creating account…' : <>Create my account <ArrowRight size={18} /></>}</button></form><div className="auth-foot">Already a member? <button className="text-button" onClick={() => auth.login(window.location.origin)}>Log in</button></div></>}</div></div>
}
