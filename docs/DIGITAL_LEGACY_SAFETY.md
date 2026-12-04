# Digital Legacy safety and implementation notes

## Current domain foundation

The shared domain layer provides `LegacyPlan` and `LegacyPlanCodec` for records in the `LEGACY` workspace.

The plan stores:
- Recipient name
- Recipient contact
- Relationship
- User-authored instructions
- A user-maintained consent checklist flag

The codec validates field lengths, requires contact information when a recipient is named, preserves the existing narrative, and round-trips multi-line instructions.

## Release safety policy

- The consent flag is a user-entered checklist state. It is not proof of identity, legal authority, recipient consent, or death.
- The codec has no network, timer, account-verification, or background-release capability.
- `canAutomaticallyRelease` always returns false.
- No automatic release or delivery should be implemented without a reviewed threat model, independent verification, explicit user authorization, legal/privacy review, and a recoverable encrypted export design.
- Do not store a plaintext master key or recovery secret in this record.
- Treat recipient contact and instructions as sensitive content. They must remain inside the encrypted record payload at persistence boundaries.

## Not yet implemented

This commit is a domain foundation, not a complete Digital Legacy workflow. The Compose editor/gallery, recipient verification, consent evidence, encrypted export package, recovery validation, recipient delivery, revocation, and platform parity remain outstanding. No release-ready claim is made.
