package marmot

import "fmt"

// Error is what Marmot answered when a call did not succeed. Status is 0 when Marmot could not be reached or its
// answer could not be read.
type Error struct {
	Status  int
	Message string
	cause   error
}

var (
	ErrInvalidRequest = &Error{Status: 400}
	ErrUnauthorized   = &Error{Status: 401}
	ErrNotFound       = &Error{Status: 404}
	ErrConflict       = &Error{Status: 409}
	ErrTimedOut       = &Error{Status: 504}
)

func (e *Error) Error() string {
	if e.Status == 0 {
		return "marmot: " + e.Message
	}
	return fmt.Sprintf("marmot: %s (HTTP %d)", e.Message, e.Status)
}

func (e *Error) Unwrap() error {
	return e.cause
}

// Is makes errors.Is(err, marmot.ErrNotFound) and the other Err values match on the status alone.
func (e *Error) Is(target error) bool {
	t, ok := target.(*Error)
	return ok && t.Message == "" && t.cause == nil && t.Status == e.Status
}
