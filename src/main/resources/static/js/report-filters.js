document.addEventListener('DOMContentLoaded', function () {
    const form = document.querySelector('.report-filters');
    const categorySelect = document.getElementById('reportCategorySelect');
    const categoryTrigger = document.getElementById('reportCategoryTrigger');
    const categoryOptions = document.getElementById('reportCategoryOptions');
    const brandSelect = document.getElementById('reportBrandSelect');
    const modelSelect = document.getElementById('reportModelSelect');
    const modelSearch = document.getElementById('reportModelSearch');
    const modelSuggestions = document.getElementById('reportModelSuggestions');
    const productSelect = document.getElementById('reportProductSelect');
    const search = document.getElementById('reportProductSearch');
    const suggestions = document.getElementById('reportProductSuggestions');
    const selectedList = document.getElementById('reportSelectedProducts');
    const hiddenInputs = document.getElementById('reportProductHiddenInputs');
    const paymentSelect = document.getElementById('reportPaymentSelect');
    const paymentTrigger = document.getElementById('reportPaymentTrigger');
    const paymentOptions = document.getElementById('reportPaymentOptions');
    const sourceInputs = Array.from(form.querySelectorAll('input[name="sources"]'));
    const productFilterSection = document.getElementById('reportProductFilterSection');
    const secondaryFilterSection = document.getElementById('reportSecondaryFilterSection');
    const customerFilter = form.querySelector('.report-customer-filter');
    const supplierFilter = form.querySelector('.report-supplier-filter');
    const customerSearch = document.getElementById('reportCustomerSearch');
    const customerIdInput = document.getElementById('reportCustomerId');
    const customerSuggestions = document.getElementById('reportCustomerSuggestions');
    const supplierSearch = document.getElementById('reportSupplierSearch');
    const supplierIdInput = document.getElementById('reportSupplierId');
    const supplierSuggestions = document.getElementById('reportSupplierSuggestions');
    const userFilter = form.querySelector('.report-user-filter');
    const paymentMethodFilter = form.querySelector('.report-payment-method-filter');
    const groupingFilter = form.querySelector('.report-grouping-filter');
    const sortFilter = form.querySelector('.report-sort-filter');
    const sortDirectionFilter = form.querySelector('.report-sort-direction-filter');
    const groupingSelect = form.querySelector('select[name="primaryGrouping"]');

    let activeSuggestionIndex = -1;
    let currentMatches = [];
    let lastClickedSuggestionIndex = -1;

    if (!form || !productSelect || !brandSelect || !modelSelect || !modelSearch || !modelSuggestions || !search) return;

    const initiallySelectedProducts = Array.from(productSelect.options)
        .filter(option => option.value && option.selected)
        .map(option => ({
            id: option.value,
            label: option.textContent.trim(),
            category: option.dataset.category || '',
            brand: option.dataset.brand || '',
            model: option.dataset.model || ''
        }));
    const searchUrl = search.dataset.searchUrl;
    const filterUrl = search.dataset.filterUrl;
    let filterOptions = [];
    let searchTimer;
    let requestSequence = 0;

    // Изборът се изпраща чрез hidden inputs, за да няма дублиране от скрития select.
    productSelect.removeAttribute('name');

    const selected = new Map(initiallySelectedProducts.map(product => [product.id, product]));
    const originalBrand = brandSelect.dataset.selectedBrand || brandSelect.value;
    const originalModel = modelSelect.dataset.selectedModel || modelSelect.value;

    function normalize(value) {
        return String(value || '')
            .toLocaleLowerCase('bg-BG')
            .replace(/,/g, '.')
            .replace(/\s+/g, ' ')
            .trim();
    }


    function updateFiltersForSources() {
        const selected = new Set(sourceInputs.filter(input => input.checked).map(input => input.value));
        const hasSales = selected.has('SALES');
        const hasDeliveries = selected.has('DELIVERIES');
        const hasPayments = selected.has('CUSTOMER_PAYMENTS') || selected.has('SUPPLIER_PAYMENTS');
        const hasBalances = selected.has('BALANCES');
        const hasStockReports = selected.has('STOCKTAKES');
        const hasOperationalReports = hasSales || hasDeliveries || hasStockReports;

        if (productFilterSection) productFilterSection.hidden = !hasOperationalReports;
        if (customerFilter) customerFilter.hidden = !(hasSales || selected.has('CUSTOMER_PAYMENTS') || hasBalances);
        if (supplierFilter) supplierFilter.hidden = !(hasDeliveries || selected.has('SUPPLIER_PAYMENTS') || hasBalances);
        if (userFilter) userFilter.hidden = !(hasSales || hasDeliveries || hasPayments || hasStockReports);
        if (paymentMethodFilter) paymentMethodFilter.hidden = !hasPayments;

        // Payments and balances are not grouped reports. Force NONE so a previously
        // selected grouping cannot silently change their output while the control is hidden.
        const canGroup = hasSales || hasDeliveries || hasStockReports;
        if (groupingFilter) groupingFilter.hidden = !canGroup;
        if (sortFilter) sortFilter.hidden = !(hasSales || hasDeliveries || hasStockReports);
        if (sortDirectionFilter) sortDirectionFilter.hidden = !(hasSales || hasDeliveries || hasStockReports);

        if (groupingSelect) {
            const stocktakeOnly = hasStockReports && !hasSales && !hasDeliveries;
            Array.from(groupingSelect.options).forEach(option => {
                option.disabled = stocktakeOnly
                    && (option.value === 'CUSTOMER' || option.value === 'SUPPLIER');
            });
            if (groupingSelect.selectedOptions.length
                    && groupingSelect.selectedOptions[0].disabled) {
                groupingSelect.value = 'NONE';
            }
        }
        if (!canGroup && groupingSelect) {
            const noneOption = Array.from(groupingSelect.options).find(option => option.value === 'NONE');
            if (noneOption) groupingSelect.value = 'NONE';
        }

        if (secondaryFilterSection) {
            const anyVisible = [customerFilter, supplierFilter, userFilter, paymentMethodFilter,
                groupingFilter, sortFilter, sortDirectionFilter]
                .some(element => element && !element.hidden);
            secondaryFilterSection.hidden = !anyVisible;
        }
    }

    sourceInputs.forEach(input => input.addEventListener('change', updateFiltersForSources));

    function setupEntitySearch(input, idInput, suggestions, getLabel) {
        if (!input || !idInput || !suggestions) return;

        let timer;
        let sequence = 0;
        let currentPage = 0;
        let lastPage = true;
        let currentItems = [];

        function render(items, append) {
            if (!append) {
                currentItems = [];
                suggestions.replaceChildren();
            }
            currentItems = currentItems.concat(items);

            items.forEach(item => {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'report-product-suggestion';
                button.textContent = getLabel(item);
                button.addEventListener('mousedown', event => event.preventDefault());
                button.addEventListener('click', () => {
                    idInput.value = item.id;
                    input.value = getLabel(item);
                    suggestions.hidden = true;
                    suggestions.replaceChildren();
                });
                suggestions.appendChild(button);
            });

            if (!currentItems.length) {
                const empty = document.createElement('div');
                empty.className = 'report-product-no-results';
                empty.textContent = 'Няма намерени резултати.';
                suggestions.appendChild(empty);
            }

            if (!lastPage) {
                const more = document.createElement('button');
                more.type = 'button';
                more.className = 'report-product-suggestion';
                more.textContent = 'Покажи още';
                more.addEventListener('mousedown', event => event.preventDefault());
                more.addEventListener('click', () => loadPage(currentPage + 1, true));
                suggestions.appendChild(more);
            }

            suggestions.hidden = false;
        }

        async function loadPage(page, append) {
            const query = input.value.trim();
            if (query.length < 2) return;

            const request = ++sequence;
            const params = new URLSearchParams({ query, page: String(page) });

            try {
                const response = await fetch(input.dataset.searchUrl + '?' + params.toString());
                if (!response.ok) throw new Error('Search failed');
                const result = await response.json();
                if (request !== sequence || input.value.trim() !== query) return;

                currentPage = result.number;
                lastPage = result.last;
                render(result.content || [], append);
            } catch (error) {
                if (request === sequence) {
                    suggestions.replaceChildren();
                    const message = document.createElement('div');
                    message.className = 'report-product-no-results';
                    message.textContent = 'Търсенето временно не е достъпно.';
                    suggestions.appendChild(message);
                    suggestions.hidden = false;
                }
            }
        }

        input.addEventListener('input', () => {
            idInput.value = '';
            clearTimeout(timer);
            sequence++;
            const query = input.value.trim();
            if (query.length < 2) {
                suggestions.replaceChildren();
                suggestions.hidden = true;
                return;
            }
            timer = setTimeout(() => loadPage(0, false), 250);
        });

        const picker = input.closest('.report-product-picker');
        document.addEventListener('click', event => {
            if (picker && event.target.closest('.report-product-picker') !== picker) {
                suggestions.hidden = true;
            }
        });
    }

    setupEntitySearch(
        customerSearch,
        customerIdInput,
        customerSuggestions,
        customer => customer.name + (customer.phoneNumber ? ' (' + customer.phoneNumber + ')' : '')
    );
    setupEntitySearch(
        supplierSearch,
        supplierIdInput,
        supplierSuggestions,
        supplier => supplier.companyName
    );

    function updatePaymentPicker() {
        if (!paymentSelect || !paymentTrigger || !paymentOptions) return;
        const selectedValues = new Set(Array.from(paymentSelect.selectedOptions).map(option => option.value));
        paymentOptions.querySelectorAll('input[type="checkbox"]').forEach(checkbox => {
            checkbox.checked = selectedValues.has(checkbox.value);
        });
        const labels = Array.from(paymentSelect.selectedOptions).map(option => option.textContent);
        paymentTrigger.textContent = labels.length ? labels.join(', ') : 'Всички методи';
    }

    paymentTrigger?.addEventListener('click', () => {
        paymentOptions.hidden = !paymentOptions.hidden;
    });

    paymentOptions?.querySelectorAll('input[type="checkbox"]').forEach(checkbox => {
        checkbox.addEventListener('change', () => {
            const option = Array.from(paymentSelect.options).find(item => item.value === checkbox.value);
            if (option) option.selected = checkbox.checked;
            updatePaymentPicker();
        });
    });

    document.addEventListener('click', event => {
        if (!event.target.closest('#reportPaymentPicker') && paymentOptions) {
            paymentOptions.hidden = true;
        }
    });

    function updateCategoryPicker() {
        if (!categorySelect || !categoryOptions || !categoryTrigger) return;
        const selectedValues = new Set(Array.from(categorySelect.selectedOptions).map(option => option.value));
        categoryOptions.querySelectorAll('input[type="checkbox"]').forEach(checkbox => {
            checkbox.checked = selectedValues.has(checkbox.value);
        });
        const labels = Array.from(categorySelect.selectedOptions).map(option => option.textContent);
        categoryTrigger.textContent = labels.length ? labels.join(', ') : 'Всички категории';
    }

    categoryTrigger?.addEventListener('click', () => {
        categoryOptions.hidden = !categoryOptions.hidden;
    });

    categoryOptions?.querySelectorAll('input[type="checkbox"]').forEach(checkbox => {
        checkbox.addEventListener('change', () => {
            const option = Array.from(categorySelect.options).find(item => item.value === checkbox.value);
            if (option) option.selected = checkbox.checked;
            categorySelect.dispatchEvent(new Event('change', { bubbles: true }));
            updateCategoryPicker();
        });
    });

    document.addEventListener('click', event => {
        if (!event.target.closest('#reportCategoryPicker') && categoryOptions) {
            categoryOptions.hidden = true;
        }
    });

    function getCategories() {
        return categorySelect
            ? Array.from(categorySelect.selectedOptions).map(option => option.value)
            : [];
    }

    function categoryMatches(product) {
        const categories = getCategories();
        return categories.length === 0 || categories.includes(product.category);
    }

    function fillSelect(select, values, placeholder, selectedValue) {
        select.replaceChildren();
        const first = document.createElement('option');
        first.value = '';
        first.textContent = placeholder;
        select.appendChild(first);

        values.forEach(value => {
            const option = document.createElement('option');
            option.value = value;
            option.textContent = value;
            select.appendChild(option);
        });

        if (selectedValue && values.includes(selectedValue)) select.value = selectedValue;
    }

    function refreshBrands(preferredBrand = brandSelect.value) {
        const categories = getCategories();
        const available = filterOptions.filter(item => !categories.length || categories.includes(item.category));
        const brands = [...new Set(available.map(item => item.brand).filter(Boolean))].sort((a,b)=>a.localeCompare(b,'bg'));
        fillSelect(brandSelect, brands, 'Всички брандове', preferredBrand);
        if (!brands.includes(brandSelect.value)) brandSelect.value = '';
        refreshModels(modelSelect.value);
    }

    function getAvailableModels() {
        const categories = getCategories();
        const available = filterOptions.filter(item =>
            (!categories.length || categories.includes(item.category)) &&
            (!brandSelect.value || item.brand === brandSelect.value));
        return [...new Set(available.map(item => item.model).filter(Boolean))]
            .sort((a, b) => a.localeCompare(b, 'bg'));
    }

    function refreshModels(preferredModel = modelSelect.value) {
        const models = getAvailableModels();
        const selectedModel = models.includes(preferredModel) ? preferredModel : '';
        modelSelect.value = selectedModel;
        modelSearch.value = selectedModel;
        modelSearch.disabled = models.length === 0;
        modelSearch.placeholder = models.length ? 'Въведи модел...' : 'Няма налични модели';
        modelSuggestions.replaceChildren();
        modelSuggestions.hidden = true;
    }

    let modelMatches = [];
    let modelDisplayedCount = 0;
    let modelLoadingMore = false;

    function appendModelSuggestions() {
        if (modelLoadingMore || modelDisplayedCount >= modelMatches.length) return;
        modelLoadingMore = true;

        const nextModels = modelMatches.slice(modelDisplayedCount, modelDisplayedCount + 10);
        nextModels.forEach(model => {
            const option = document.createElement('button');
            option.type = 'button';
            option.className = 'report-product-suggestion';
            option.textContent = model;
            option.addEventListener('mousedown', event => event.preventDefault());
            option.addEventListener('click', () => {
                modelSearch.value = model;
                modelSelect.value = model;
                modelSuggestions.hidden = true;
                modelSuggestions.replaceChildren();
                modelSelect.dispatchEvent(new Event('change', { bubbles: true }));
            });
            modelSuggestions.appendChild(option);
        });

        modelDisplayedCount += nextModels.length;
        modelLoadingMore = false;
    }

    function renderModelSuggestions() {
        const query = normalize(modelSearch.value);
        modelSuggestions.replaceChildren();
        modelMatches = [];
        modelDisplayedCount = 0;
        modelLoadingMore = false;

        if (!query) {
            modelSuggestions.hidden = true;
            return;
        }

        modelMatches = getAvailableModels()
            .filter(model => normalize(model).includes(query));

        if (!modelMatches.length) {
            const empty = document.createElement('div');
            empty.className = 'report-product-no-results';
            empty.textContent = 'Няма намерени модели.';
            modelSuggestions.appendChild(empty);
        } else {
            appendModelSuggestions();
        }

        modelSuggestions.hidden = false;
    }

    modelSuggestions.addEventListener('scroll', () => {
        if (!modelSuggestions.hidden && modelDisplayedCount < modelMatches.length
                && modelSuggestions.scrollTop + modelSuggestions.clientHeight
                    >= modelSuggestions.scrollHeight - 45) {
            appendModelSuggestions();
        }
    });

    async function loadFilterOptions() {
        const response = await fetch(filterUrl);
        if (!response.ok) throw new Error('Неуспешно зареждане на продуктовите филтри.');
        filterOptions = await response.json();
        refreshBrands(originalBrand);
        refreshModels(originalModel);
    }

    let nextOffset = 0;
    let hasMoreMatches = false;
    let loadingMoreMatches = false;
    let activeSearchKey = '';

    function buildSearchKey() {
        return JSON.stringify({
            query: normalize(search.value),
            categories: getCategories(),
            brand: brandSelect.value,
            model: modelSelect.value
        });
    }

    async function fetchProductMatches(reset = false) {
        const query = normalize(search.value);
        if (!query) {
            requestSequence++;
            currentMatches = [];
            nextOffset = 0;
            hasMoreMatches = false;
            loadingMoreMatches = false;
            activeSearchKey = '';
            suggestions.replaceChildren();
            suggestions.hidden = true;
            return;
        }

        const searchKey = buildSearchKey();
        if (reset) {
            requestSequence++;
            currentMatches = [];
            nextOffset = 0;
            hasMoreMatches = true;
            activeSearchKey = searchKey;
            suggestions.scrollTop = 0;
        } else if (loadingMoreMatches || !hasMoreMatches || searchKey !== activeSearchKey) {
            return;
        }

        const sequence = requestSequence;
        loadingMoreMatches = true;
        const params = new URLSearchParams({ query, offset: String(nextOffset) });
        getCategories().forEach(category => params.append('categories', category));
        if (brandSelect.value) params.set('brand', brandSelect.value);
        if (modelSelect.value) params.set('model', modelSelect.value);

        try {
            const response = await fetch(searchUrl + '?' + params.toString());
            if (!response.ok) throw new Error('Search failed');
            const matches = await response.json();
            if (sequence !== requestSequence || searchKey !== buildSearchKey()) return;

            currentMatches = reset ? matches : currentMatches.concat(matches);
            nextOffset += matches.length;
            hasMoreMatches = matches.length === 40;
            renderSuggestionsFromMatches();
        } catch (error) {
            if (sequence === requestSequence) {
                suggestions.replaceChildren();
                const message = document.createElement('div');
                message.className = 'report-product-no-results';
                message.textContent = 'Търсенето временно не е достъпно.';
                suggestions.appendChild(message);
                suggestions.hidden = false;
            }
        } finally {
            if (sequence === requestSequence) {
                loadingMoreMatches = false;

                // If the first batch does not fill the visible list, load the next batch automatically.
                if (hasMoreMatches && !suggestions.hidden
                        && suggestions.scrollHeight <= suggestions.clientHeight + 2) {
                    fetchProductMatches(false);
                }
            }
        }
    }

    function renderSuggestions() {
        clearTimeout(searchTimer);
        requestSequence++;
        loadingMoreMatches = false;
        searchTimer = setTimeout(() => fetchProductMatches(true), 250);
    }

    function renderSelected() {
        selectedList.replaceChildren();
        hiddenInputs.replaceChildren();

        selected.forEach(product => {
            const chip = document.createElement('div');
            chip.className = 'report-selected-product';

            const label = document.createElement('span');
            label.textContent = product.label;
            chip.appendChild(label);

            const removeButton = document.createElement('button');
            removeButton.type = 'button';
            removeButton.textContent = '×';
            removeButton.setAttribute('aria-label', 'Премахни продукта');
            removeButton.addEventListener('click', () => {
                selected.delete(product.id);
                renderSelected();
                updateSuggestionSelection();
                search.focus();
            });
            chip.appendChild(removeButton);
            selectedList.appendChild(chip);

            const hidden = document.createElement('input');
            hidden.type = 'hidden';
            hidden.name = 'productIds';
            hidden.value = product.id;
            hiddenInputs.appendChild(hidden);
        });
    }

    function updateSuggestionSelection() {
        suggestions.querySelectorAll('.report-product-suggestion').forEach(button => {
            button.classList.toggle('is-selected', selected.has(button.dataset.productId));
        });
    }

    function selectSuggestion(index, event) {
        const match = currentMatches[index];
        if (!match) return;

        const product = {
            id: String(match.id),
            label: match.label,
            category: match.category,
            brand: match.brand,
            model: match.model
        };

        if (event.shiftKey && lastClickedSuggestionIndex >= 0) {
            const from = Math.min(lastClickedSuggestionIndex, index);
            const to = Math.max(lastClickedSuggestionIndex, index);

            if (!event.ctrlKey && !event.metaKey) selected.clear();

            for (let i = from; i <= to; i++) {
                const rangeMatch = currentMatches[i];
                const rangeProduct = {
                    id: String(rangeMatch.id),
                    label: rangeMatch.label,
                    category: rangeMatch.category,
                    brand: rangeMatch.brand,
                    model: rangeMatch.model
                };
                selected.set(rangeProduct.id, rangeProduct);
            }
        } else if (event.ctrlKey || event.metaKey) {
            if (selected.has(product.id)) selected.delete(product.id);
            else selected.set(product.id, product);

            lastClickedSuggestionIndex = index;
        } else {
            selected.clear();
            selected.set(product.id, product);
            lastClickedSuggestionIndex = index;
        }

        renderSelected();
        updateSuggestionSelection();
    }

    function renderSuggestionsFromMatches() {
        const previousScrollTop = suggestions.scrollTop;
        suggestions.replaceChildren();
        activeSuggestionIndex = -1;

        if (!currentMatches.length) {
            const empty = document.createElement('div');
            empty.className = 'report-product-no-results';
            empty.textContent = 'Няма намерени продукти с тази стойност.';
            suggestions.appendChild(empty);
        } else {
            currentMatches.forEach((item, index) => {
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'report-product-suggestion';
                button.dataset.productId = String(item.id);
                button.textContent = item.label;
                button.classList.toggle('is-selected', selected.has(button.dataset.productId));
                button.addEventListener('mousedown', event => event.preventDefault());
                button.addEventListener('mouseenter', () => setActiveSuggestion(index));
                button.addEventListener('click', event => selectSuggestion(index, event));
                suggestions.appendChild(button);
            });
        }

        suggestions.hidden = false;
        suggestions.scrollTop = previousScrollTop;
    }

    suggestions.addEventListener('scroll', () => {
        if (!suggestions.hidden && hasMoreMatches && !loadingMoreMatches
                && suggestions.scrollTop + suggestions.clientHeight >= suggestions.scrollHeight - 45) {
            fetchProductMatches(false);
        }
    });

    function setActiveSuggestion(index) {
        const items = Array.from(suggestions.querySelectorAll('.report-product-suggestion'));
        if (!items.length) return;
        activeSuggestionIndex = Math.max(0,Math.min(index,items.length-1));
        items.forEach((item,i)=>item.classList.toggle('is-active',i===activeSuggestionIndex));
        items[activeSuggestionIndex].scrollIntoView({block:'nearest'});
    }

    function chooseActiveSuggestion() {
        const item=suggestions.querySelectorAll('.report-product-suggestion')[activeSuggestionIndex];
        if(item) item.click();
    }

    categorySelect?.addEventListener('change', () => {
        lastClickedSuggestionIndex = -1;
        selected.forEach((product, id) => {
            if (!categoryMatches(product)) selected.delete(id);
        });
        refreshBrands('');
        renderSelected();
        renderSuggestions();
    });

    brandSelect.addEventListener('change', () => {
        lastClickedSuggestionIndex = -1;
        refreshModels('');
        renderSuggestions();
    });

    modelSelect.addEventListener('change', () => {
        lastClickedSuggestionIndex = -1;
        renderSuggestions();
    });

    modelSearch.addEventListener('input', () => {
        modelSelect.value = '';
        renderModelSuggestions();
        modelSelect.dispatchEvent(new Event('change', { bubbles: true }));
    });

    modelSearch.addEventListener('focus', renderModelSuggestions);
    modelSearch.addEventListener('keydown', event => {
        if (event.key === 'Escape') modelSuggestions.hidden = true;
    });

    document.addEventListener('click', event => {
        if (!event.target.closest('#reportProductFilterSection .report-product-picker')) {
            modelSuggestions.hidden = true;
        }
    });
    search.addEventListener('input', () => {
        lastClickedSuggestionIndex = -1;
        renderSuggestions();
    });
    search.addEventListener('keydown', event => {
        const items = suggestions.querySelectorAll('.report-product-suggestion');
        if (event.key === 'ArrowDown' && !suggestions.hidden && items.length) {
            event.preventDefault();
            setActiveSuggestion(activeSuggestionIndex + 1);
        } else if (event.key === 'ArrowUp' && !suggestions.hidden && items.length) {
            event.preventDefault();
            setActiveSuggestion(activeSuggestionIndex < 0 ? items.length - 1 : activeSuggestionIndex - 1);
        } else if (event.key === 'Enter' && !suggestions.hidden && items.length) {
            event.preventDefault();
            if (activeSuggestionIndex < 0) setActiveSuggestion(0);
            chooseActiveSuggestion();
        } else if (event.key === 'Escape') {
            suggestions.hidden = true;
        }
    });

    document.addEventListener('click', event => {
        if (!event.target.closest('#reportProductPicker')) suggestions.hidden = true;
    });

    updateCategoryPicker();
    updatePaymentPicker();
    updateFiltersForSources();
    loadFilterOptions().catch(error => console.error(error));
    renderSelected();
});