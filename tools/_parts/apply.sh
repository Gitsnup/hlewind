#!/bin/sh
# Applies the patches that came with the repository API and removes the folder.
set -eu
cd "$(dirname "$0")/../.."
for p in tools/_parts/*.patch; do
    echo "applying $p"
    git apply "$p"
done
rm -rf tools/_parts
