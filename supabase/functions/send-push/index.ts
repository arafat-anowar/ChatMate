// Supabase Edge Function: send-push
// Verifies the sender's Firebase ID token against Google's public JWKS,
// enforces the exact two-UID allowlist, fetches the partner's FCM token from Firestore,
// and sends a strictly contentless high-priority data-only FCM HTTP v1 push.
//
// Deploy:
//   supabase functions deploy send-push --no-verify-jwt
//
// Required secrets (set via `supabase secrets set`, NEVER commit):
//   FIREBASE_PROJECT_ID
//   ALLOWED_UID_A
//   ALLOWED_UID_B
//   FIREBASE_SERVICE_ACCOUNT_JSON

import { createRemoteJWKSet, jwtVerify, SignJWT, importPKCS8 } from "npm:jose@5.9.6";

const GOOGLE_JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com")
);

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

const jsonHeaders = {
  "Content-Type": "application/json",
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: jsonHeaders });
  }
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405,
      headers: jsonHeaders,
    });
  }

  try {
    const projectId = Deno.env.get("FIREBASE_PROJECT_ID") ?? "";
    const uidA = Deno.env.get("ALLOWED_UID_A") ?? "";
    const uidB = Deno.env.get("ALLOWED_UID_B") ?? "";
    const saRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON") ?? "";

    if (!projectId || !uidA || !uidB || !saRaw) {
      return new Response(JSON.stringify({ error: "Function secrets are not configured" }), {
        status: 500,
        headers: jsonHeaders,
      });
    }

    const allowedUids = new Set([uidA, uidB]);

    // 1. Extract and verify sender's Firebase ID token
    const authHeader = req.headers.get("Authorization") ?? "";
    const idToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    if (!idToken) {
      return new Response(JSON.stringify({ error: "Missing Authorization token" }), {
        status: 401,
        headers: jsonHeaders,
      });
    }

    const { payload } = await jwtVerify(idToken, GOOGLE_JWKS, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
    });

    const senderUid = typeof payload.sub === "string" ? payload.sub : "";
    if (!allowedUids.has(senderUid)) {
      return new Response(JSON.stringify({ error: "Unauthorized sender" }), {
        status: 403,
        headers: jsonHeaders,
      });
    }

    // 2. Validate recipient is strictly the OTHER allowed user
    const body = await req.json();
    const recipientUid = typeof body?.recipientUid === "string" ? body.recipientUid : "";
    if (!allowedUids.has(recipientUid) || recipientUid === senderUid) {
      return new Response(JSON.stringify({ error: "Invalid recipient" }), {
        status: 403,
        headers: jsonHeaders,
      });
    }

    // 3. Mint Google OAuth2 access token from service account
    const serviceAccount: ServiceAccount = JSON.parse(saRaw);
    const accessToken = await getGoogleAccessToken(serviceAccount);

    // 4. Read recipient's FCM token from Firestore REST API
    const userDocUrl =
      `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/users/${recipientUid}`;
    const userResp = await fetch(userDocUrl, {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    if (!userResp.ok) {
      return new Response(JSON.stringify({ error: "Recipient profile not found" }), {
        status: 404,
        headers: jsonHeaders,
      });
    }
    const userDoc = await userResp.json();
    const fcmToken = userDoc?.fields?.fcmToken?.stringValue ?? "";
    if (!fcmToken) {
      return new Response(JSON.stringify({ ok: true, skipped: "no_fcm_token" }), {
        status: 200,
        headers: jsonHeaders,
      });
    }

    // 5. Send strictly contentless, high-priority data-only FCM HTTP v1 push
    const fcmUrl = `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`;
    const fcmResp = await fetch(fcmUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: fcmToken,
          data: {
            event: "new_message",
          },
          android: {
            priority: "HIGH",
          },
        },
      }),
    });

    if (!fcmResp.ok) {
      let fcmErrorStatus = "UNKNOWN";
      try {
        const errBody = await fcmResp.json();
        fcmErrorStatus = errBody?.error?.status ?? errBody?.error?.message ?? "UNKNOWN";
      } catch {
        // Ignore parse failure
      }
      return new Response(
        JSON.stringify({ error: "FCM delivery failed", status: fcmResp.status, reason: fcmErrorStatus }),
        {
          status: 502,
          headers: jsonHeaders,
        }
      );
    }

    return new Response(JSON.stringify({ ok: true }), {
      status: 200,
      headers: jsonHeaders,
    });
  } catch {
    return new Response(JSON.stringify({ error: "Internal error" }), {
      status: 500,
      headers: jsonHeaders,
    });
  }
});

async function getGoogleAccessToken(sa: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const normalizedKey = sa.private_key.replace(/\\n/g, "\n");
  const privateKey = await importPKCS8(normalizedKey, "RS256");
  const assertion = await new SignJWT({
    scope:
      "https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore",
  })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(sa.client_email)
    .setSubject(sa.client_email)
    .setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(privateKey);

  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!tokenResp.ok) {
    throw new Error("Failed to exchange Google service account assertion");
  }
  const tokenJson = await tokenResp.json();
  return tokenJson.access_token as string;
}
