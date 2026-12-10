# Serper API key rotation (2026-12-10)

The production `SERPER_API_KEY` was replaced in Vercel on 2026-12-10 because the previous key ran out of credits (place search returned "tool error").

- The key itself is never stored in the repository.
- Vercel applies environment variables only to NEW builds; a plain Redeploy of the same commit is skipped by `scripts/vercel-ignore.mjs`, so this note is committed to produce a new production build.
- Revoke the old key in the Serper dashboard after the new build is verified.
