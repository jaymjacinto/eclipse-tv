# One TMDB key for Eclipse

The project owner sets this up once. The TV app will use the public Worker address. Keep the TMDB key private. The Worker can receive title IDs and metadata searches, so disclose this to viewers before distribution.

1. On a computer, sign in at https://dash.cloudflare.com and open Workers & Pages → Create application. Start with a basic JavaScript Worker (Hello World if offered). Choose eclipse-tmdb as the name, then deploy. If prompted, pick a workers.dev subdomain.
2. Open the Worker → Edit code. Replace the entire starter script with the contents of Eclipse-Worker.txt, then deploy. If you used a Git-connected template, replace its Worker entry file instead and deploy that revision through the connected repository. Never put the key in the script.
3. In the Worker, select Settings → Variables and Secrets → Add. Select Secret. Set the name to TMDB_API_KEY and paste either the TMDB v3 API key or API Read Access Token as the value, without quotes. Click Deploy. Do this only on Cloudflare.
4. Visit the production HTTPS workers.dev address shown in the overview. The response should read “Eclipse connected to TMDB”. If it asks for a secret, check the name and deployment. If rejected, recheck the key in Cloudflare. If you see Hello World, deploy the replacement code.
5. Send just the public URL to the Eclipse developer. No key, dashboard link, login or screenshot is needed. The URL needs to go into the Android build before other TVs can use this service.

## Public rollout

This is a public, read-only relay. Anyone with its address can use the supported metadata endpoints against your quota. It drops incoming headers, limits paths and parameters, and caches successful non-search metadata for 15 minutes. In-memory throttling is per Worker instance and resets on restart. Before wider distribution configure a rate limiting binding named LIMITER, monitor usage, review TMDB licensing and attribution, and avoid logging request URLs with private data. Rotate the secret in Cloudflare if needed. Disabling the Worker stops access.

Cloudflare references

- https://developers.cloudflare.com/workers/get-started/dashboard/
- https://developers.cloudflare.com/workers/configuration/secrets/
- https://developers.cloudflare.com/workers/runtime-apis/bindings/rate-limit/
