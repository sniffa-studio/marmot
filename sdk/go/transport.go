package marmot

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/url"
	"slices"
	"strings"
)

type transport struct {
	base  string
	token string
	http  *http.Client
}

func (t *transport) send(ctx context.Context, method, path string, query url.Values, body any, expected []int, out any) (int, error) {
	target := t.base + path
	if len(query) > 0 {
		target += "?" + query.Encode()
	}
	var payload io.Reader
	if body != nil {
		encoded, err := json.Marshal(body)
		if err != nil {
			return 0, &Error{Message: "could not encode the request: " + err.Error(), cause: err}
		}
		payload = bytes.NewReader(encoded)
	}
	request, err := http.NewRequestWithContext(ctx, method, target, payload)
	if err != nil {
		return 0, &Error{Message: "could not build the request: " + err.Error(), cause: err}
	}
	request.Header.Set("Accept", "application/json")
	request.Header.Set("User-Agent", "marmot-sdk-go")
	if t.token != "" {
		request.Header.Set("Authorization", "Bearer "+t.token)
	}
	if body != nil {
		request.Header.Set("Content-Type", "application/json")
	}
	response, err := t.http.Do(request)
	if err != nil {
		return 0, &Error{Message: "could not reach Marmot at " + t.base + ": " + err.Error(), cause: err}
	}
	defer response.Body.Close()
	raw, err := io.ReadAll(response.Body)
	if err != nil {
		return response.StatusCode, &Error{Message: "could not read the answer: " + err.Error(), cause: err}
	}
	isJSON := strings.Contains(response.Header.Get("Content-Type"), "json")
	if !slices.Contains(expected, response.StatusCode) {
		return response.StatusCode, &Error{Status: response.StatusCode, Message: problem(raw, isJSON, response.StatusCode)}
	}
	if out == nil || len(raw) == 0 {
		return response.StatusCode, nil
	}
	if text, ok := out.(*string); ok && !isJSON {
		*text = string(raw)
		return response.StatusCode, nil
	}
	if err := json.Unmarshal(raw, out); err != nil {
		return response.StatusCode, &Error{Message: "unexpected answer from Marmot: " + err.Error(), cause: err}
	}
	return response.StatusCode, nil
}

func problem(raw []byte, isJSON bool, status int) string {
	if isJSON {
		var body struct {
			Error  *string `json:"error"`
			Output *string `json:"output"`
		}
		if json.Unmarshal(raw, &body) == nil {
			if body.Error != nil {
				return *body.Error
			}
			if body.Output != nil {
				return *body.Output
			}
		}
	}
	return http.StatusText(status)
}
