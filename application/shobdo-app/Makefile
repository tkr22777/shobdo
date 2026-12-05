.PHONY : test spin-up-mongodb-container spin-up-redis-container

NETWORK_NAME="shobdo_net"
SUBNET="172.10.0.0/16"
SHOBDO_PORT="9000"
SHOBDO_IP="172.10.0.3"
MONGO_HOST_IP="172.10.0.4"
REDIS_HOST_IP="172.10.0.5"
MONGO_CONNECTION_STRING="mongodb://172.10.0.4:27017/shobdo"
DOCKER_IMAGE_NAME="shobdo-app"

clean:
	sbt clean

test: spin-up-mongodb-container spin-up-redis-container
	sbt test

clean-test: spin-up-mongodb-container spin-up-redis-container
	sbt clean test

run: spin-up-mongodb-container spin-up-redis-container
	sbt clean run

build: spin-up-mongodb-container spin-up-redis-container
	rm -rf target/universal/*
	sbt clean test dist

# The commit the image is built from; /api/v1/health reports it.
GIT_BUILD_ARGS = --build-arg GIT_COMMIT=$(shell git rev-parse HEAD) \
	--build-arg GIT_COMMIT_DATE=$(shell git log -1 --format=%cI) \
	--build-arg GIT_BRANCH=$(shell git rev-parse --abbrev-ref HEAD)

build-docker-image:
	# Build from pre-built zip file
	docker build --no-cache=true --build-arg BUILD_FROM_SOURCE=false $(GIT_BUILD_ARGS) -t ${DOCKER_IMAGE_NAME} .

build-docker-image-from-source:
	# Build from source
	docker build --no-cache=true $(GIT_BUILD_ARGS) -t ${DOCKER_IMAGE_NAME} .

exec-shobdo-container-cli:
	docker exec -it shobdo-instance /bin/bash

spin-up-dockerized-service-only:
	-docker network create --subnet=${SUBNET} ${NETWORK_NAME}
	-docker rm -f shobdo-instance #cleanup existing instance
	docker run --net ${NETWORK_NAME} --ip ${SHOBDO_IP} \
		--env SHOBDO_MONGODB_HOSTNAME=${MONGO_HOST_IP} \
		--env SHOBDO_REDIS_HOSTNAME=${REDIS_HOST_IP} \
		--env SHOBDO_MONGODB_CONNECTION_STRING=${MONGO_CONNECTION_STRING} \
		--env SHOBDO_SESSION_SECRET \
		-p ${SHOBDO_PORT}:9000 --name shobdo-instance -i -t ${DOCKER_IMAGE_NAME}

spin-up-dockerized-service-clean-slate: spin-up-mongodb-container spin-up-redis-container
	-docker network create --subnet=${SUBNET} ${NETWORK_NAME}
	-docker rm -f shobdo-instance #cleanup existing instance
	docker run --net ${NETWORK_NAME} --ip ${SHOBDO_IP} \
		--env SHOBDO_MONGODB_HOSTNAME=${MONGO_HOST_IP} \
		--env SHOBDO_REDIS_HOSTNAME=${REDIS_HOST_IP} \
		--env SHOBDO_MONGODB_CONNECTION_STRING=${MONGO_CONNECTION_STRING} \
		--env SHOBDO_SESSION_SECRET \
		-p ${SHOBDO_PORT}:9000 --name shobdo-instance -i -t ${DOCKER_IMAGE_NAME}

spin-up-mongodb-container:
	-docker network create --subnet=${SUBNET} ${NETWORK_NAME}
	-docker rm -f mongo-instance #cleanup existing instance
	docker run --net ${NETWORK_NAME} --ip ${MONGO_HOST_IP} -p 27017:27017 \
		-v $(PWD)/../../data/mongodump:/mongoshobdodump \
		--name mongo-instance -i -t -d mongo

exec-mongodb-container-cli:
	docker exec -it mongo-instance /bin/bash

spin-up-redis-container:
	echo "Redis is disabled for now"
	# -docker network create --subnet=${SUBNET} ${NETWORK_NAME}
	# -docker rm -f redis-instance #cleanup existing instance
	# docker run --net ${NETWORK_NAME} --ip ${REDIS_HOST_IP} -p 6379:6379 \
	# 	--name redis-instance -i -t -d redis

exec-redis-container-cli:
	echo "Redis is disabled for now"
	# docker exec -it redis-instance redis-cli --raw
