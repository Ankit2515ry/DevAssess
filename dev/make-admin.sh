#!/bin/bash
# Gives a user the role ADMIN on this computer, or takes it away. See dev/README.md.
#   dev/make-admin.sh                    lists the users and their roles
#   dev/make-admin.sh USER_ID            this user becomes an administrator
#   dev/make-admin.sh USER_ID remove     and is none any more
# The role is part of the sign-in, so sign out and in again afterwards.
set -euo pipefail
cd "$(dirname "$0")/.."

sql() { docker compose -f dev/compose.yml exec -T postgres psql -U postgres -d identity -v ON_ERROR_STOP=1 "$@"; }
list() {
  sql <<< "SELECT u.id, u.display_name, string_agg(r.role, ', ' ORDER BY r.role) AS roles
           FROM users u LEFT JOIN user_roles r ON r.user_id = u.id GROUP BY u.id ORDER BY u.created_at;"
}

if [ -z "${1:-}" ]; then list; exit; fi
[[ "$1" =~ ^[0-9a-f-]{36}$ ]] || { echo "This is not a user ID. Run dev/make-admin.sh to see them."; exit 1; }
found=$(sql -At -v id="$1" <<< "SELECT count(*) FROM users WHERE id = :'id'::uuid;")
[ "$found" = 1 ] || { echo "There is no user with this ID"; exit 1; }
case "${2:-}" in
  "")     sql -q -v id="$1" <<< "INSERT INTO user_roles VALUES (:'id'::uuid, 'ADMIN') ON CONFLICT DO NOTHING;" ;;
  remove) sql -q -v id="$1" <<< "DELETE FROM user_roles WHERE user_id = :'id'::uuid AND role = 'ADMIN';" ;;
  *)      echo "Usage: dev/make-admin.sh [USER_ID [remove]]"; exit 1 ;;
esac
list
echo "Now sign out and in again on the web page."
