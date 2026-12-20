import pytest

from library.models import Book

pytestmark = pytest.mark.django_db


def test_lists_books(client):
    Book.objects.create(title="Emma", copies=2)

    books = client.get("/books").json()

    assert [(b["title"], b["copies"], b["available"]) for b in books] == [("Emma", 2, 2)]


def test_adds_a_book(client):
    answer = client.post("/books", {"title": "Dune", "copies": 3}, content_type="application/json")

    assert answer.status_code == 201
    assert Book.objects.get().title == "Dune"


def test_lends_a_book(client):
    book = Book.objects.create(title="Emma")

    answer = client.post(f"/books/{book.id}/loans", {"member": "Asha"}, content_type="application/json")

    assert answer.status_code == 201
    loan = answer.json()
    assert (loan["book"], loan["member"], loan["returned"]) == (book.id, "Asha", False)
