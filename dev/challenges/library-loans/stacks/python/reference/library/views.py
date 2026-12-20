import json

from django.db.models import Count, F, Q
from django.http import HttpResponseNotAllowed, JsonResponse
from django.views.decorators.http import require_POST

from library.models import Book, Loan


def books_with_free_copies():
    """One query for all books, instead of one more query for each book."""
    open_loans = Count("loans", filter=Q(loans__returned=False))
    return Book.objects.annotate(available=F("copies") - open_loans)


def book_to_json(book):
    return {
        "id": book.id,
        "title": book.title,
        "copies": book.copies,
        "available": book.available,
    }


def loan_to_json(loan):
    return {"id": loan.id, "book": loan.book_id, "member": loan.member, "returned": loan.returned}


def read_json(request):
    """The JSON object in the body of the request. Anything else counts as an empty object."""
    try:
        data = json.loads(request.body)
    except ValueError:
        return {}
    return data if isinstance(data, dict) else {}


def problem(status, message):
    return JsonResponse({"error": message}, status=status)


def books(request):
    if request.method == "GET":
        return JsonResponse([book_to_json(b) for b in books_with_free_copies().order_by("id")], safe=False)
    if request.method == "POST":
        data = read_json(request)
        title = data.get("title")
        copies = data.get("copies", 1)
        if not isinstance(title, str) or not title.strip():
            return problem(400, "The title is required")
        if type(copies) is not int or copies < 1:
            return problem(400, "There must be at least one copy")
        book = Book.objects.create(title=title.strip(), copies=copies)
        return JsonResponse(book_to_json(books_with_free_copies().get(id=book.id)), status=201)
    return HttpResponseNotAllowed(["GET", "POST"])


@require_POST
def lend(request, book_id):
    book = books_with_free_copies().filter(id=book_id).first()
    if book is None:
        return problem(404, "There is no such book")
    member = read_json(request).get("member")
    if not isinstance(member, str) or not member.strip():
        return problem(400, "The member is required")
    if book.available < 1:
        return problem(409, "All copies are lent")
    loan = Loan.objects.create(book_id=book.id, member=member.strip())
    return JsonResponse(loan_to_json(loan), status=201)


@require_POST
def give_back(request, loan_id):
    # One guarded UPDATE: of two returns at the same moment, only one changes the row
    changed = Loan.objects.filter(id=loan_id, returned=False).update(returned=True)
    loan = Loan.objects.filter(id=loan_id).first()
    if loan is None:
        return problem(404, "There is no such loan")
    if not changed:
        return problem(409, "The book was returned before")
    return JsonResponse(loan_to_json(loan))
