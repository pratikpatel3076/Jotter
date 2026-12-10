import { useState } from 'react'
import { Link, useSearchParams, useNavigate } from 'react-router-dom'
import { Eye, EyeOff, Lock, Key, ShieldCheck } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { authApi } from '@/services/api'
import {
  generateMasterKey,
  generateRecoveryKey,
  recoverMasterKey,
  wrapMasterKey,
  InvalidRecoveryKeyError,
} from '@/crypto/encryption'

export default function ResetPasswordPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const token = params.get('token') ?? ''
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [recoveryKey, setRecoveryKey] = useState('')
  const [showPass, setShowPass] = useState(false)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [hasRecoveryKey, setHasRecoveryKey] = useState(true)
  const [acceptNotesLost, setAcceptNotesLost] = useState(false)
  const [newRecoveryKey, setNewRecoveryKey] = useState<string | null>(null)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    if (password !== confirmPassword) { setError('Passwords do not match'); return }
    if (!token) { setError('Invalid reset token'); return }
    if (password.length < 8) { setError('Password must be at least 8 characters'); return }
    if (hasRecoveryKey && !recoveryKey.trim()) { setError('Enter your recovery key'); return }
    if (!hasRecoveryKey && !acceptNotesLost) {
      setError('Confirm that you understand your existing notes cannot be recovered')
      return
    }
    setLoading(true)
    try {
      if (hasRecoveryKey) {
        // Unlock the existing master key with the recovery key, then re-wrap it
        // under the new password. The recovery key never leaves this device.
        const { data } = await authApi.getRecoveryBundle(token)
        const masterKey = await recoverMasterKey(JSON.parse(data.recovery_bundle), recoveryKey)
        const wrapped = await wrapMasterKey(masterKey, password)
        await authApi.resetPassword({
          token,
          new_password: password,
          encrypted_master_key: JSON.stringify(wrapped),
          kdf_salt: wrapped.salt,
        })
        navigate('/login?reset=success')
      } else {
        // No recovery key: start a new, empty vault. Notes encrypted with the
        // old master key stay unreadable.
        const masterKey = await generateMasterKey()
        const wrapped = await wrapMasterKey(masterKey, password)
        const recovery = await generateRecoveryKey(masterKey)
        await authApi.resetPassword({
          token,
          new_password: password,
          encrypted_master_key: JSON.stringify(wrapped),
          kdf_salt: wrapped.salt,
          recovery_bundle: JSON.stringify(recovery.encrypted_with_recovery),
        })
        setNewRecoveryKey(recovery.recovery_key)
      }
    } catch (err: unknown) {
      if (err instanceof InvalidRecoveryKeyError) {
        setError(err.message)
      } else {
        const e = err as { response?: { data?: { detail?: string } } }
        setError(e?.response?.data?.detail ?? 'Failed to reset password')
      }
    } finally {
      setLoading(false)
    }
  }

  if (!token) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background px-4">
        <div className="text-center">
          <p className="text-red-400 mb-4">Invalid or expired reset link.</p>
          <Link to="/forgot-password" className="text-primary hover:underline">Request new link</Link>
        </div>
      </div>
    )
  }

  if (newRecoveryKey) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background px-4">
        <div className="w-full max-w-sm rounded-2xl border border-border/60 bg-surface-1 p-6 shadow-xl">
          <h2 className="mb-2 text-xl font-semibold">Save your new recovery key</h2>
          <p className="mb-4 text-sm text-muted-foreground">
            Your password was reset and a new, empty vault was created. Your old recovery key no longer works.
            Store this one somewhere safe: it is the only way back into your notes if you forget your password again.
          </p>
          <code className="mb-4 block break-all rounded-xl bg-surface-2 p-3 text-xs">{newRecoveryKey}</code>
          <Button className="w-full" onClick={() => navigate('/login?reset=success')}>
            I saved it, continue to login
          </Button>
        </div>
      </div>
    )
  }

  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-background px-4 py-10">
      <div className="mb-8 flex flex-col items-center gap-3">
        <div className="flex h-16 w-16 items-center justify-center rounded-2xl bg-primary/20">
          <ShieldCheck className="h-8 w-8 text-primary" />
        </div>
        <h1 className="text-2xl font-extrabold">Jotter</h1>
      </div>

      <div className="w-full max-w-sm rounded-2xl border border-border/60 bg-surface-1 p-6 shadow-xl">
        <h2 className="mb-1 text-xl font-semibold">Set new password</h2>
        <p className="mb-5 text-sm text-muted-foreground">Choose a strong password for your vault.</p>

        {error && (
          <div className="mb-4 rounded-xl border border-red-800/40 bg-red-950/30 px-4 py-3 text-sm text-red-400">{error}</div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <Input
            label="New Password"
            type={showPass ? 'text' : 'password'}
            placeholder="New strong password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            leftIcon={<Lock className="h-4 w-4" />}
            rightIcon={
              <button type="button" onClick={() => setShowPass(!showPass)}>
                {showPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            }
            required
          />

          <Input
            label="Confirm Password"
            type={showPass ? 'text' : 'password'}
            placeholder="Repeat new password"
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            leftIcon={<Lock className="h-4 w-4" />}
            error={confirmPassword && confirmPassword !== password ? 'Passwords do not match' : undefined}
            required
          />

          <div className="space-y-3 rounded-xl border border-border/60 bg-surface-2 p-3">
            <label className="flex cursor-pointer items-center gap-2 text-sm font-medium">
              <input
                type="radio"
                name="recovery-mode"
                checked={hasRecoveryKey}
                onChange={() => setHasRecoveryKey(true)}
                className="h-4 w-4 accent-primary"
              />
              I have my recovery key
            </label>
            {hasRecoveryKey && (
              <Input
                label="Recovery Key"
                type="text"
                placeholder="XX-XX-XX-..."
                value={recoveryKey}
                onChange={(e) => setRecoveryKey(e.target.value)}
                leftIcon={<Key className="h-4 w-4" />}
              />
            )}
            <label className="flex cursor-pointer items-center gap-2 text-sm font-medium">
              <input
                type="radio"
                name="recovery-mode"
                checked={!hasRecoveryKey}
                onChange={() => setHasRecoveryKey(false)}
                className="h-4 w-4 accent-primary"
              />
              I don't have my recovery key
            </label>
            {!hasRecoveryKey && (
              <label className="flex cursor-pointer items-start gap-2 text-xs text-red-400">
                <input
                  type="checkbox"
                  checked={acceptNotesLost}
                  onChange={(e) => setAcceptNotesLost(e.target.checked)}
                  className="mt-0.5 h-4 w-4 accent-primary"
                />
                I understand my existing notes will stay encrypted and cannot be read. A new, empty vault will be created.
              </label>
            )}
          </div>

          <Button type="submit" size="lg" className="w-full" loading={loading}>
            Reset Password
          </Button>
        </form>

        <Link to="/login" className="mt-4 block text-center text-sm text-muted-foreground hover:text-foreground">
          Back to login
        </Link>
      </div>
    </div>
  )
}
