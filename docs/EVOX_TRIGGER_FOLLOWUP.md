# Evolution X 12.5 trigger follow-up (2.8.1 test)

Physical test: both SAR keys emitted F7/F8 DOWN and UP with ABS_DISTANCE and SYN_REPORT. Bridge 0.3.5 was inactive; manually running bridge-control.sh on activated the merged touch proxy and AW haptics physically worked. The original config was unchanged. This does not establish whether a mapped game profile was active.

- Custom ROM shortcut reader now accepts the observed EV_KEY edge only; ABS_DISTANCE and SYN_REPORT no longer masquerade as presses/releases.
- With global haptics enabled, an accepted custom-ROM trigger action can vibrate even if no shortcut is assigned. Existing safety gates and mapped-game exclusion remain in place.
- Module invocation uses sh as physically tested and requires the live virtual input event device before reporting activation. The health check detects missing virtual input and retries existing eligible mappings; no global forced activation.
- Stock shortcut and native TGK policy is unchanged; stock physical regression testing still required.
- RGB register programming is unchanged pending direct hardware test.
