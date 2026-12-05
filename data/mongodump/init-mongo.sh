#!/bin/bash
# Restores the committed seed and creates the indexes. Runs automatically on first container
# start via /docker-entrypoint-initdb.d/ (MongoDB only runs these scripts when /data/db is
# empty). `make restore-seed` runs it again by hand; that replaces the local data.
set -e

echo "Restoring Shobdo dictionary dump..."
mongorestore --archive=/mongoshobdodump/Dictionary.gz --gzip --drop
echo "Creating indexes..."
mongosh --quiet Dictionary /mongoshobdodump/create-indexes.js
echo "Restore complete."
