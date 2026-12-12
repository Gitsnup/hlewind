#!/bin/sh
# Applies the sent patch once all parts are in place, then removes the folder.
# The workflow files are left out: a push made with the job token is not
# allowed to change .github/workflows. Those files are sent separately.
set -eu
cd "$(dirname "$0")/../.."
for i in 1 2 3 4 5 6 7; do
    if [ ! -f "tools/_parts/all.patch.$i" ]; then
        echo "part $i is missing, wait for the rest"
        exit 0
    fi
done
cat tools/_parts/all.patch.* > /tmp/all.patch
echo "d1718c452b7c1a6fdcd806df2a047904addbf030de2ea2ec3f635a70044d7221  /tmp/all.patch" | sha256sum -c -
git apply --exclude='.github/workflows/*' /tmp/all.patch
rm -rf tools/_parts
