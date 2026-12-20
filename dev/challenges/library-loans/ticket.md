# LIB-8: Members can borrow books

The library has a small API for its books. Until now, the librarians write loans on paper. They want the API to do it.

## What we need

`POST /books/{id}/loans` with `{"member": "Asha"}` lends one copy of a book:

- Answer `201 Created` with the loan: `{"id": 1, "book": 3, "member": "Asha", "returned": false}`.
- The member is missing, empty or only spaces: `400 Bad Request`.
- The book doesn't exist: `404 Not Found`.
- All copies are lent: `409 Conflict`.

`POST /loans/{id}/return` gives the copy back:

- Answer `200 OK` with the loan, now with `"returned": true`.
- The loan doesn't exist: `404 Not Found`.
- It was returned before: `409 Conflict`.

`GET /books` must show in `available` how many copies are free right now. Today it always shows all copies.

## Good to know

- Start in `library/views.py` and `library/urls.py`. The table for loans already exists, see `library/models.py`.
- Run the visible tests with the button in the tab **Tests**, or with `pytest tests/visible`. Some of them fail until you solve the ticket.
- To try the API in a terminal: `python manage.py migrate`, then `python manage.py runserver`. Use `curl` from a second terminal.
- There is no internet in this workspace. Django and pytest are already installed.
