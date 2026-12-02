-- ============================================================================
-- Message requests: close two races (audit 2/12/2026)
--
-- The rules are UNCHANGED: a sender may send at most 3 messages to a pending request, and may start at most 10 new requests in 24 hours.
-- What changes is that the two limits can no longer be beaten by sending in parallel.
--
--   chat_request_gate   counted the sender's messages with no lock, so four messages sent at the same instant each saw "2 so far" and all passed.
--                       It now locks the thread row first (FOR UPDATE), so a second send waits for the first to commit and then counts it.
--                       The recipient's reply (chat_request_accept) updates the same row and simply queues behind the lock.
--   chat_start_direct   counted the day's new requests with no lock, so ten-plus parallel calls to different people each saw "9" and all passed.
--                       It now takes a transaction-scoped advisory lock on the caller before the count.
--
-- Only the bodies of two existing functions change (same signatures, same grants). Nothing is added, dropped or rewritten in data.
-- ROLLBACK: re-apply 20261210_message_requests.sql (CREATE OR REPLACE restores the two bodies).
-- ============================================================================

CREATE OR REPLACE FUNCTION public.chat_request_gate()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $fn$
DECLARE
  v_state  TEXT;
  v_sender UUID;
BEGIN
  -- FOR UPDATE: two sends into the same request run one after the other, so the count below includes the one that just committed.
  SELECT request_state, request_sender INTO v_state, v_sender FROM public.chat_threads WHERE id = NEW.thread_id FOR UPDATE;
  IF v_state IS NOT NULL AND NEW.sender_id IS NOT NULL AND NEW.sender_id = v_sender THEN
    IF v_state = 'declined' THEN
      RAISE EXCEPTION 'request_limit' USING ERRCODE = '22023';
    END IF;
    IF NEW.media_path IS NOT NULL THEN
      RAISE EXCEPTION 'request_text_only' USING ERRCODE = '22023';
    END IF;
    IF (SELECT count(*) FROM public.chat_messages WHERE thread_id = NEW.thread_id AND sender_id = v_sender) >= 3 THEN
      RAISE EXCEPTION 'request_limit' USING ERRCODE = '22023';
    END IF;
  END IF;
  RETURN NEW;
END;
$fn$;
REVOKE ALL ON FUNCTION public.chat_request_gate() FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION public.chat_start_direct(p_target UUID)
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $fn$
DECLARE
  v_me      UUID := auth.uid();
  v_key     TEXT;
  v_thread  UUID;
  v_request BOOLEAN := false;
BEGIN
  IF v_me IS NULL THEN
    RAISE EXCEPTION 'not_authenticated' USING ERRCODE = '42501';
  END IF;
  IF COALESCE((auth.jwt()->>'is_anonymous')::boolean, false) THEN
    RAISE EXCEPTION 'anonymous_not_allowed' USING ERRCODE = '42501';
  END IF;
  IF p_target IS NULL OR p_target = v_me THEN
    RAISE EXCEPTION 'invalid_target' USING ERRCODE = '22023';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM auth.users WHERE id = p_target) THEN
    RAISE EXCEPTION 'invalid_target' USING ERRCODE = '22023';
  END IF;

  -- A block stops EVERY contact, a request included, and says the same thing as "no such account" (no enumeration oracle).
  IF EXISTS (
    SELECT 1 FROM public.chat_blocks
     WHERE (blocker_id = v_me AND blocked_id = p_target)
        OR (blocker_id = p_target AND blocked_id = v_me)
  ) OR p_target = ANY (safety_private.blocked_ids()) THEN
    RAISE EXCEPTION 'invalid_target' USING ERRCODE = '22023';
  END IF;

  v_key := LEAST(v_me::text, p_target::text) || ':' || GREATEST(v_me::text, p_target::text);

  -- An existing conversation (a pending request included) always wins: opening it again is not a new request.
  SELECT id INTO v_thread FROM public.chat_threads WHERE direct_key = v_key AND kind = 'direct';
  IF v_thread IS NOT NULL THEN
    RETURN v_thread;
  END IF;

  IF NOT public.chat_can_reach(p_target) THEN
    -- Not mutually reachable: this becomes a REQUEST, within the daily ceiling of 10 new ones per sender.
    -- The lock serialises one person's concurrent starts so the count below cannot be raced; it is released when the transaction ends.
    PERFORM pg_advisory_xact_lock(hashtext('chat_request_start:' || v_me::text));
    IF (SELECT count(*) FROM public.chat_threads
         WHERE created_by = v_me AND request_started_at > now() - interval '24 hours') >= 10 THEN
      RAISE EXCEPTION 'request_daily_limit' USING ERRCODE = '53400';
    END IF;
    v_request := true;
  END IF;

  INSERT INTO public.chat_threads (kind, direct_key, created_by, request_state, request_sender, request_started_at)
       VALUES ('direct', v_key, v_me,
               CASE WHEN v_request THEN 'pending' END,
               CASE WHEN v_request THEN v_me END,
               CASE WHEN v_request THEN now() END)
  ON CONFLICT (direct_key) WHERE kind = 'direct' DO NOTHING
    RETURNING id INTO v_thread;

  IF v_thread IS NULL THEN
    SELECT id INTO v_thread FROM public.chat_threads
     WHERE direct_key = v_key AND kind = 'direct';
    RETURN v_thread;
  END IF;

  INSERT INTO public.chat_participants (thread_id, user_id)
       VALUES (v_thread, v_me), (v_thread, p_target)
  ON CONFLICT DO NOTHING;

  RETURN v_thread;
END;
$fn$;
REVOKE ALL ON FUNCTION public.chat_start_direct(UUID) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.chat_start_direct(UUID) TO authenticated, service_role;
