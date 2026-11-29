# Security and data transmission

## What leaves your process

- **PostHog (remote evaluation):** every uncached evaluation sends an HTTPS request to the configured `host` containing the project API key, the distinct id (your targeting key), and the attributes you put in the context as person properties, plus `groups` / `group_properties`. Do not put data in the context that you do not want PostHog to receive. With `send-feature-flag-events=true` (default) PostHog additionally receives a `$feature_flag_called` event with the distinct id per evaluation; set it to `false` to avoid that.
- **GrowthBook:** the SDK downloads the feature definitions from `<apiHost>/api/features/<clientKey>` and evaluates locally. Context attributes stay in your JVM; Tally does not enable GrowthBook remote evaluation. The client key is part of the request URL. Use `decryption-key` if the payload is encrypted.
- Targeting keys and attributes are user data: apply your own privacy rules (pseudonymous ids, no secrets or sensitive personal data as attributes).

## Secrets

- API keys, client keys and decryption keys are secrets: pass them through environment variables or a secret manager, never commit them.
- `PostHogFeatureProviderConfiguration`, `GrowthBookFeatureProviderConfiguration` and the Boot `TallyProperties` redact keys in `toString`; failure messages never contain keys, context values or provider-supplied text. `PostHogFeatureProviderConfiguration` rejects hosts containing credentials.
- Do not log a `FeatureProviderConfiguration` field by field, or your own copy of the key.

## Logging

Tally logs through the SLF4J API (ADR 0007, see the troubleshooting section in [usage](usage.md)). It **never logs** project API keys, client keys, decryption keys, authorization values, `FeatureContext` attributes, targeting keys or flag values; flag keys, error codes, runtime names, hosts and the provider's own error text may appear. Tests assert this. `FeatureContext.toString()` prints only whether a targeting key is present and the attribute count; `InvalidFeatureContextException` names an attribute path, never its value. Vendor SDKs have their own logging (PostHog: a no-op logger, GrowthBook and OpenFeature: SLF4J): configure their levels, and do not log contexts in your own hooks.

## Failure behaviour

Evaluation never throws for provider or runtime problems and the caller default is authoritative, so an outage degrades to your defaults rather than failing requests. Choose defaults that are safe (usually "feature off"). Note that PostHog transport failures are indistinguishable from a missing flag (see [providers](providers.md)).

## Supply chain

- The only repository outside Maven Central is JitPack, restricted via `exclusiveContent` to the GrowthBook SDK group and checksum-pinned in this repository's `gradle/verification-metadata.xml`; consumers using GrowthBook must add JitPack themselves (see [providers](providers.md#growthbook)). Only the GrowthBook SDK is checksum-verified.
- Runtime resource handling: each runtime owns and closes its vendor client; Tally never calls the global OpenFeature shutdown.

Report vulnerabilities privately to the maintainer via GitHub (no dedicated security policy file exists yet).
