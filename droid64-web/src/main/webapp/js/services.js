// droiD64 web services start page: runs the try-it forms against the services.
(function () {
	'use strict';

	function show(result, cls, text, status) {
		result.textContent = '';
		var element = document.createElement(cls === 'json' ? 'pre' : 'p');
		if (cls !== 'json') {
			element.className = cls;
		}
		if (status) {
			// A C64 style status word, like ?ERROR or LOADING, in the Commodore font
			var word = document.createElement('span');
			word.className = 'status';
			word.textContent = status;
			element.appendChild(word);
			if (text) {
				element.appendChild(document.createTextNode(' '));
			}
		}
		element.appendChild(document.createTextNode(text || ''));
		result.appendChild(element);
	}

	function fileName(response, fallback) {
		var disposition = response.headers.get('Content-Disposition') || '';
		var utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition);
		if (utf8) {
			return decodeURIComponent(utf8[1]);
		}
		var plain = /filename="([^"]+)"/i.exec(disposition);
		return plain ? plain[1] : fallback;
	}

	function download(blob, name, result) {
		var url = URL.createObjectURL(blob);
		result.textContent = '';
		var p = document.createElement('p');
		p.className = 'ok';
		var status = document.createElement('span');
		status.className = 'status';
		status.textContent = 'READY. ' + blob.size + ' BYTES.';
		p.appendChild(status);
		p.appendChild(document.createTextNode(' '));
		var link = document.createElement('a');
		link.href = url;
		link.download = name;
		link.textContent = 'Save ' + name;
		p.appendChild(link);
		result.appendChild(p);
		link.click();
	}

	function submit(event) {
		event.preventDefault();
		var form = event.target;
		var result = form.parentElement.querySelector('.result');
		var button = form.querySelector('button');
		var data = new FormData(form);
		// Leave out empty optional fields, so the service uses its defaults
		Array.from(data.keys()).forEach(function (key) {
			var value = data.get(key);
			if (typeof value === 'string' && value === '') {
				data.delete(key);
			}
		});
		// Services use POST with the form as multipart/form-data, except types which uses GET
		var method = form.dataset.method || 'POST';
		button.disabled = true;
		show(result, 'ok', '', 'LOADING');
		fetch(form.getAttribute('action'), method === 'GET' ? { method: 'GET' } : { method: 'POST', body: data })
			.then(function (response) {
				var type = response.headers.get('Content-Type') || '';
				if (type.indexOf('application/json') === 0) {
					return response.json().then(function (json) {
						if (!response.ok) {
							show(result, 'error', json.error || '', '?' + response.status + ' ERROR');
						} else {
							show(result, 'json', JSON.stringify(json, null, 2));
						}
					});
				}
				if (!response.ok) {
					show(result, 'error', '', '?' + response.status + ' ERROR');
					return null;
				}
				return response.blob().then(function (blob) {
					download(blob, fileName(response, 'download.bin'), result);
				});
			})
			.catch(function (error) {
				show(result, 'error', String(error), '?ERROR');
			})
			.finally(function () {
				button.disabled = false;
			});
	}

	function loadTypes() {
		var select = document.getElementById('create-type');
		fetch('api/types')
			.then(function (response) { return response.json(); })
			.then(function (types) {
				select.textContent = '';
				types.forEach(function (t) {
					var option = document.createElement('option');
					option.value = t.type;
					option.textContent = t.name + ' (' + t.extension + ')';
					option.dataset.extension = t.extension;
					select.appendChild(option);
				});
				select.dispatchEvent(new Event('change'));
			})
			.catch(function () {
				select.textContent = '';
				var option = document.createElement('option');
				option.textContent = 'D64';
				option.value = 'D64';
				select.appendChild(option);
			});
		// Suggest a file name with the extension of the type
		select.addEventListener('change', function () {
			var name = document.getElementById('create-name');
			var option = select.selectedOptions[0];
			if (option && option.dataset.extension) {
				var base = name.value.replace(/\.[^.]*(\.gz)?$/i, '') || 'new';
				name.value = base + option.dataset.extension;
			}
		});
	}

	document.querySelectorAll('form[data-service]').forEach(function (form) {
		form.addEventListener('submit', submit);
	});
	loadTypes();
}());
