.PHONY : install-hooks
# Install git hooks from scripts/hooks/ into .git/hooks/.
# Run once after cloning: make install-hooks
install-hooks:
	cp scripts/hooks/pre-commit .git/hooks/pre-commit
	chmod +x .git/hooks/pre-commit
	@echo "Installed pre-commit hook."

# Generate client/react/.env.local from deploy/local.env.
# Consumed by Vite as import.meta.env.VITE_GOOGLE_CLIENT_ID.
generate-react-env:
	@if [ ! -f deploy/local.env ]; then \
		echo "ERROR: deploy/local.env not found."; \
		echo "       Copy deploy/local.env.template to deploy/local.env and fill in your values."; \
		exit 1; \
	fi
	$(eval GOOGLE_CLIENT_ID=$(shell grep --color=never '^SHOBDO_GOOGLE_CLIENT_ID=' deploy/local.env | cut -d'=' -f2-))
	$(eval GOOGLE_IOS_CLIENT_ID=$(shell grep --color=never '^SHOBDO_GOOGLE_IOS_CLIENT_ID=' deploy/local.env | cut -d'=' -f2-))
	@echo "VITE_GOOGLE_CLIENT_ID=$(GOOGLE_CLIENT_ID)" > client/react/.env.local
	@echo "VITE_GOOGLE_IOS_CLIENT_ID=$(GOOGLE_IOS_CLIENT_ID)" >> client/react/.env.local
	@echo "Generated client/react/.env.local"

# Generate sitemap.xml from the MongoDB BSON dump into client/react/public/sitemap.xml
generate-sitemap:
	node scripts/generate-sitemap.mjs

# Rebuild the search box's sound-alike data from the seed (commit the result after a seed update)
generate-phonetic-data:
	node scripts/generate-phonetic-data.mjs

# Install React dependencies and build the production bundle into client/react/dist/
build-react: generate-react-env generate-sitemap
	npm --prefix client/react install
	npm --prefix client/react run build

start-docker-compose: build-react
	docker-compose -f deploy/docker-compose.yml up -d

# The commit a Docker image is built from; /api/v1/health reports it.
GIT_BUILD_ARGS = --build-arg GIT_COMMIT=$(shell git rev-parse HEAD) \
	--build-arg GIT_COMMIT_DATE=$(shell git log -1 --format=%cI) \
	--build-arg GIT_BRANCH=$(shell git rev-parse --abbrev-ref HEAD)

build-combined-image:
	$(eval GOOGLE_CLIENT_ID=$(shell grep --color=never '^SHOBDO_GOOGLE_CLIENT_ID=' deploy/local.env | cut -d'=' -f2-))
	docker build \
		--build-arg VITE_GOOGLE_CLIENT_ID=$(GOOGLE_CLIENT_ID) \
		$(GIT_BUILD_ARGS) \
		-f deploy/Dockerfile \
		-t shobdo-combined \
		.

start-docker-compose-combined: build-combined-image
	docker-compose -f deploy/docker-compose-combined.yml up -d

stop-docker-compose-combined:
	docker-compose -f deploy/docker-compose-combined.yml down

# Reloads the committed seed into the running compose mongo and creates the indexes.
# Replaces the local Dictionary data.
restore-seed:
	docker-compose -f deploy/docker-compose.yml exec -T mongo bash /docker-entrypoint-initdb.d/init-mongo.sh

stop-docker-compose:
	docker-compose -f deploy/docker-compose.yml down
