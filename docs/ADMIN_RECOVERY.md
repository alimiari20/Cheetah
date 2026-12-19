# Local administrator recovery

Use the same operating-system account and its original `.cheetah-ludo` profile.
Close the application before restoring files. Keep a private backup of the whole
profile with access restricted to its owner. Update it after changing a factor.
Never share the key, saved verifiers or backup with a bug report.

On first use of an intact legacy account, authentication migrates its verifier
records and both attempt counters together under the profile lock. A legacy
counter that never existed is indistinguishable from one lost before upgrade.
Restore known missing legacy data before migrating. A password-only account
still enrolls a code after proving the password.

After migration, `admin.state` holds the password and code verifiers, independent
failure counts and absolute expiry times. Its dedicated `admin.state.auth-key`
authenticates the file. Keep these files together. SQLite is a reporting mirror.
Do not use a database restore to reset an account or recover a lockout.

* For an active lockout, wait for its deadline. Restarting will not shorten it.
* If `admin.credentials` is missing, try normal sign-in. The application recreates
  the compatibility copy from authenticated state. Your original secrets still apply.
* If the credentials copy is malformed, sign-in fails closed. With the signed
  state and key intact, preserve the damaged copy separately under owner-only
  access and retry sign-in with the original credentials.
* Missing or damaged legacy lockout copies do not override signed counters.
* If the signed state or key is lost or fails verification, restore the latest
  trusted matching profile backup. Do not remove the remaining files or
  re-register. There is no unauthenticated password reset. An old backup can
  restore obsolete credentials and deadlines.

The design assumes the operating-system account is trusted. Someone who can
replace the complete profile, obtain the signing key or roll back both files
can defeat local protections. Do not alternate old and upgraded applications
on a migrated profile.
