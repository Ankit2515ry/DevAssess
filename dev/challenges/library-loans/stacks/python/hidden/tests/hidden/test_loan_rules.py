import pytest

from library.models import Book

pytestmark = pytest.mark.django_db


def lend(client, book_id, body=None):
    body = {"member": "Asha"} if body is None else body
    return client.post(f"/books/{book_id}/loans", body, content_type="application/json")


def available(client, book_id):
    return next(b["available"] for b in client.get("/books").json() if b["id"] == book_id)


@pytest.fixture
def book():
    return Book.objects.create(title="Emma", copies=2)


def test_a_loan_needs_a_member(client, book):
    for body in ({}, {"member": ""}, {"member": "   "}):
        assert lend(client, book.id, body).status_code == 400
    assert available(client, book.id) == 2


def test_an_unknown_book_is_not_found(client, book):
    assert lend(client, book.id).status_code == 201  # so that a missing address doesn't count
    assert lend(client, book.id + 1000).status_code == 404


def test_the_list_counts_free_copies(client, book):
    other = Book.objects.create(title="Dune", copies=5)
    lend(client, book.id)
    assert available(client, book.id) == 1
    assert available(client, other.id) == 5


def test_only_free_copies_can_be_lent(client, book):
    assert [lend(client, book.id).status_code for _ in range(3)] == [201, 201, 409]
    assert available(client, book.id) == 0


def test_a_returned_copy_is_free_again(client, book):
    loan = lend(client, book.id).json()
    lend(client, book.id)
    answer = client.post(f"/loans/{loan['id']}/return")
    assert answer.status_code == 200
    assert answer.json()["returned"] is True
    assert available(client, book.id) == 1
    assert lend(client, book.id).status_code == 201


def test_a_loan_is_returned_only_once(client, book):
    loan = lend(client, book.id).json()
    codes = [client.post(f"/loans/{loan['id']}/return").status_code for _ in range(2)]
    assert codes == [200, 409]
    assert client.post(f"/loans/{loan['id'] + 1000}/return").status_code == 404
    assert available(client, book.id) == 2


def test_a_book_needs_a_title(client):
    assert client.post("/books", {"title": " "}, content_type="application/json").status_code == 400
