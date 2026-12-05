# Digital Legacy safety and implementation notes

## Current domain foundation

The shared domain layer provides `LegacyPlan` and `LegacyPlanCodec` for records in the `LEGACY` workspace.

The plan stores:
- Recipient name
- Recipient contact
- Relationship
- User-authored instructions
- A user-maintained consent checklist flag

The codec validates field lengths and control characters, requires contact information when a recipient is named, preserves the existing narrative, and round-trips multi-line instructions. The shared Compose editor exposes recipient details, relationship, private instructions and a user-maintained discussion checklist. Workspace cards show only the recipient name/relationship and checklist state; contact details and instructions are not shown in the card summary.

## Release safety policy

- The consent flag is a user-entered checklist state. It is not proof of identity, legal authority, recipient consent, or death.
- The codec has no network, timer, account-verification, or background-release capability.
- `canAutomaticallyRelease` always returns false.
- No automatic release or delivery should be implemented without a reviewed threat model, independent verification, explicit user authorization, legal/privacy review, and a recoverable encrypted export design.
- Do not store a plaintext master key or recovery secret in this record.
- Treat recipient contact and instructions as sensitive content. They must remain inside the encrypted record payload at persistence boundaries.
- The existing Android encrypted backup archive includes workspace records, so Legacy records are included in that general archive. The archive verifier authenticates and parses the complete backup without importing it. This is not a recipient-specific export, delivery workflow or legal handover package.
- The editor warns users not to store passwords, PINs, recovery codes or plaintext secret keys. The consent checkbox is explicitly described as unverified.

## Not yet implemented

This remains an incomplete Digital Legacy workflow. Recipient identity verification, independently verifiable consent evidence, recipient-specific encrypted export, recovery validation, recipient delivery, revocation, and Windows parity remain outstanding. General Android encrypted backup support does not complete these features. No automatic release or release-ready claim is made.
