package com.maislog.nextpad.core.tab;

import com.maislog.nextpad.core.document.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Manages open document tabs.
 */
public class TabManager {
    private final List<Document> documents;
    private int activeIndex;

    public TabManager() {
        this.documents = new ArrayList<>();
        this.activeIndex = -1;
    }

    /**
     * Creates a new empty document and adds it as a tab.
     */
    public Document createNewDocument() {
        Document doc = new Document();
        documents.add(doc);
        activeIndex = documents.size() - 1;
        return doc;
    }

    /**
     * Adds an existing document as a tab.
     */
    public void addDocument(Document document) {
        documents.add(document);
        activeIndex = documents.size() - 1;
    }

    /**
     * Closes the document at the specified index.
     */
    public boolean closeDocument(int index) {
        if (index < 0 || index >= documents.size()) {
            return false;
        }

        documents.remove(index);

        if (documents.isEmpty()) {
            activeIndex = -1;
        } else if (activeIndex >= documents.size()) {
            activeIndex = documents.size() - 1;
        }

        return true;
    }

    /**
     * Makes the document list match the tabs on screen (order and membership),
     * e.g. after the user drags tabs into a new order or closes some.
     */
    public void syncWith(List<Document> tabOrder) {
        documents.clear();
        documents.addAll(tabOrder);
        if (activeIndex >= documents.size()) {
            activeIndex = documents.size() - 1;
        }
    }

    /**
     * Closes the given document (matched by identity).
     */
    public boolean closeDocument(Document document) {
        for (int i = 0; i < documents.size(); i++) {
            if (documents.get(i) == document) {
                return closeDocument(i);
            }
        }
        return false;
    }

    /**
     * Closes all documents.
     */
    public void closeAll() {
        documents.clear();
        activeIndex = -1;
    }

    /**
     * Closes all documents except the one at the specified index.
     */
    public void closeOthers(int index) {
        if (index < 0 || index >= documents.size()) {
            return;
        }

        Document keepDocument = documents.get(index);
        documents.clear();
        documents.add(keepDocument);
        activeIndex = 0;
    }

    /**
     * Gets the currently active document.
     */
    public Optional<Document> getActiveDocument() {
        if (activeIndex >= 0 && activeIndex < documents.size()) {
            return Optional.of(documents.get(activeIndex));
        }
        return Optional.empty();
    }

    /**
     * Sets the active document by index.
     */
    public void setActiveIndex(int index) {
        if (index >= 0 && index < documents.size()) {
            this.activeIndex = index;
        }
    }

    public int getActiveIndex() {
        return activeIndex;
    }

    public List<Document> getDocuments() {
        return new ArrayList<>(documents);
    }

    public int getDocumentCount() {
        return documents.size();
    }

    public boolean hasModifiedDocuments() {
        return documents.stream().anyMatch(Document::isModified);
    }
}
