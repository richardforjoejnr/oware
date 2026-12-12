# Monorepo root. `make <target>` forwards to ios/apps/$(APP) (default lelu-oware).
#   make test APP=lelu-oware      make open      make engine-test      make new-app NAME=my-app
APP ?= lelu-oware
APP_DIR := ios/apps/$(APP)

# Keep each app's Xcode project in step with the checkout: regenerate after branch switches and pulls.
hooks:                ## Regenerate Xcode projects automatically after git checkout / pull
	git config core.hooksPath scripts/githooks
	@echo "Git hooks on: Xcode projects regenerate after checkout and pull."

.PHONY: hooks help bootstrap apps project family archive test open clean e2e e2e-build e2e-studio e2e-ts engine-test new-app

help:                 ## List targets
	@grep -hE '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  %-14s %s\n", $$1, $$2}'

bootstrap:            ## Install local tooling and generate every app's Xcode project
	scripts/bootstrap.sh

apps:                 ## List the apps in this repo
	@ls -1 apps

engine-test:          ## Shared package tests (Command Line Tools are enough)
	cd ios/packages/OwareEngine && swift test --parallel
	cd ios/packages/SupportKit && swift test
	cd ios/packages/LudoEngine && swift test --parallel
	@rm -rf ios/packages/*/.swiftpm   # swift test leaves a workspace here that confuses Xcode's package graph

project family archive test open clean e2e e2e-build e2e-studio e2e-ts:   ## Forwarded to ios/apps/$(APP)
	$(MAKE) -C $(APP_DIR) $@

new-app:              ## Scaffold ios/apps/$(NAME) from ios/templates/app (NAME=my-app DISPLAY="My App")
	scripts/new-app.sh "$(NAME)" "$(DISPLAY)"
