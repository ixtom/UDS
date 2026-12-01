// #portrait-form holds the Cloudinary settings. On the edit pages it is its own form with a
// Save button; on the create duelist page it is a plain wrapper with no button of its own.
const form = document.getElementById('portrait-form');
const choose = document.getElementById('choose-portrait');
const save = form.querySelector('[type="submit"]');
const preview = document.getElementById('portrait-preview');
const message = document.getElementById('portrait-status');

if (!window.cloudinary) {
    choose.disabled = true;
    message.textContent = 'The image uploader could not load. Refresh to try again.';
} else {
    // Optional fixed crop shape as width / height, set with data-aspect-ratio
    // (0.5625 = 9:16 for duelist portraits). Without it the crop is free-form and skippable.
    const aspectRatio = parseFloat(form.dataset.aspectRatio) || null;
    const widget = window.cloudinary.createUploadWidget({
        cloudName: form.dataset.cloud,
        uploadPreset: form.dataset.preset,
        sources: ['local'],
        resourceType: 'image',
        clientAllowedFormats: ['jpeg', 'jpg', 'png'],
        maxFileSize: 5 * 1024 * 1024,
        cropping: true,
        croppingAspectRatio: aspectRatio,
        croppingShowDimensions: true,
        showSkipCropButton: !aspectRatio,
        singleUploadAutoClose: false,
        multiple: false
    }, (error, result) => {
        if (error) {
            message.textContent = 'The upload failed. Choose a JPEG or PNG and try again.';
        } else if (result?.event === 'success') {
            const originalUrl = result.info.secure_url;
            const url = result.info.coordinates?.custom?.length
                ? originalUrl.replace('/image/upload/', '/image/upload/c_crop,g_custom/')
                : originalUrl;
            document.getElementById('uploaded-image-url').value = url;
            preview.src = url;
            preview.hidden = false;
            if (save) {
                save.disabled = false;
            }
            choose.textContent = choose.dataset.replaceLabel || choose.textContent;
            message.textContent = form.dataset.readyMessage || 'Preview ready. Save your changes to apply it.';
        }
    });
    choose.addEventListener('click', () => widget.open());
}
