# Lelu TroTro — per-app targets (also reachable from the repo root: make <target> APP=lelu-trotro).
# The root Makefile forwards project, family, archive, test, open, clean and e2e* here, so every
# app answers all of them, even if only with a hint.
ROOT := $(abspath $(dir $(lastword $(MAKEFILE_LIST)))/../../..)
# Apple Developer Team ID for signing (not a secret), as in Lelu Oware.
export DEVELOPMENT_TEAM ?= 2H3QQFZLL3
SIM  = $$($(ROOT)/scripts/pick-simulator.sh)

.PHONY: project family archive test open clean e2e e2e-build e2e-studio e2e-ts

project:              ## Generate LeluTrotro.xcodeproj from project.yml
	xcodegen generate

test: project         ## Run unit + UI tests on a simulator
	set -o pipefail; xcodebuild test -project LeluTrotro.xcodeproj -scheme LeluTrotro \
	  -destination "platform=iOS Simulator,name=$(SIM)" CODE_SIGNING_ALLOWED=NO | xcbeautify

open: project         ## Generate and open in Xcode
	open LeluTrotro.xcodeproj

# Upload from your Mac: a Release archive stamped with the same build-number scheme as CI (UTC date
# and time), opened in Xcode's Organizer. Then: Distribute App ▸ App Store Connect ▸ Upload.
# The marketing version stays whatever project.yml says (scripts/next_version.py reads this repo's
# single release line; give a second app its own tags before relying on it).
archive: project      ## Archive for TestFlight/App Store with a fresh build number, open in Organizer
	set -o pipefail; xcodebuild archive -project LeluTrotro.xcodeproj -scheme LeluTrotro -configuration Release \
	  -destination 'generic/platform=iOS' -archivePath build/LeluTrotro.xcarchive -allowProvisioningUpdates \
	  CURRENT_PROJECT_VERSION=$$(date -u +%Y%m%d%H%M) | xcbeautify
	open build/LeluTrotro.xcarchive

# Free Apple IDs ("Personal Team") should not claim the real bundle id: this variant uses
# com.richardforjoe.lelutrotro.family so the app installs on family iPhones from Xcode. If you add capabilities a
# Personal Team cannot sign (Game Center, iCloud, ...), strip their entitlements here as
# ios/apps/lelu-oware/Makefile does.
family:               ## Xcode project for family iPhones with a free Apple ID
	xcodegen generate
	sed -i '' -e 's/PRODUCT_BUNDLE_IDENTIFIER = com.richardforjoe.lelutrotro;/PRODUCT_BUNDLE_IDENTIFIER = com.richardforjoe.lelutrotro.family;/' \
	  LeluTrotro.xcodeproj/project.pbxproj
	open LeluTrotro.xcodeproj

clean:
	rm -rf LeluTrotro.xcodeproj DerivedData build

e2e-build: project    ## Build a Debug simulator app into ./build (for Maestro / Appium suites)
	set -o pipefail; xcodebuild build -project LeluTrotro.xcodeproj -scheme LeluTrotro -configuration Debug \
	  -destination "platform=iOS Simulator,name=$(SIM)" \
	  -derivedDataPath build CODE_SIGNING_ALLOWED=NO | xcbeautify

e2e e2e-studio e2e-ts: ## End-to-end suites: not set up for this app yet
	@echo "No end-to-end suite for Lelu TroTro yet. Copy ios/apps/lelu-oware/.maestro (for 'make e2e' / 'e2e-studio')"
	@echo "or ios/apps/lelu-oware/e2e (for 'make e2e-ts') and the matching targets from ios/apps/lelu-oware/Makefile."
	@exit 1
